package io.github.valeriisynenko.claudestat.ui

import com.intellij.openapi.application.EDT
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.fileEditor.FileEditorManagerEvent
import com.intellij.openapi.fileEditor.FileEditorManagerListener
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import io.github.valeriisynenko.claudestat.air.AirSessionResolver
import io.github.valeriisynenko.claudestat.bridge.BridgeInstaller
import io.github.valeriisynenko.claudestat.bridge.BridgeStatus
import io.github.valeriisynenko.claudestat.bridge.ProjectOverrideDetector
import io.github.valeriisynenko.claudestat.data.ClaudePaths
import io.github.valeriisynenko.claudestat.data.SessionSnapshot
import io.github.valeriisynenko.claudestat.data.SessionStore
import io.github.valeriisynenko.claudestat.logic.LimitsResolver
import io.github.valeriisynenko.claudestat.logic.OTHER_SESSION_WINDOW
import io.github.valeriisynenko.claudestat.logic.SessionSelector
import io.github.valeriisynenko.claudestat.settings.ClaudeStatSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.nio.file.InvalidPathException
import java.nio.file.Path
import java.time.Duration
import java.time.Instant

/**
 * Computes the widget views for one project. All filesystem work (session ownership, Air identity lookup,
 * bridge status, override detection) happens here on a background dispatcher; widgets only read [context]/[limits].
 */
@Service(Service.Level.PROJECT)
class ProjectSessionTracker(private val project: Project, private val cs: CoroutineScope) {
    private val _context = MutableStateFlow(
        WidgetText.context(null, emptyList(), emptyList(), ClaudeStatSettings.getInstance().contextThresholds, Instant.now(), BridgeStatus.CONNECTED, false),
    )
    private val _limits = MutableStateFlow(
        WidgetText.limits(LimitsResolver.resolve(emptyList(), Instant.now()), ClaudeStatSettings.getInstance().limitThresholds, Instant.now()),
    )
    val context: StateFlow<ContextView> = _context
    val limits: StateFlow<LimitsView> = _limits

    /** Selected editor file, captured on the EDT by the listener; read by the recompute coroutine. */
    private val selectedFile = MutableStateFlow<VirtualFile?>(null)
    private val tick = MutableStateFlow(0L)

    init {
        project.messageBus.connect(cs).subscribe(
            FileEditorManagerListener.FILE_EDITOR_MANAGER,
            object : FileEditorManagerListener {
                override fun selectionChanged(event: FileEditorManagerEvent) {
                    selectedFile.value = event.newFile
                }
            },
        )
        cs.launch(Dispatchers.EDT) {
            if (selectedFile.value == null) {
                selectedFile.value = FileEditorManager.getInstance(project).selectedEditor?.file
            }
        }
        cs.launch {
            while (true) {
                delay(TICK_MS)
                tick.value++
            }
        }
        cs.launch(Dispatchers.IO) {
            combine(service<SessionStore>().snapshots, selectedFile, tick) { snaps, file, _ -> snaps to file }
                .collectLatest { (snaps, file) ->
                    try {
                        recompute(snaps, file)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        LOG.warn("Widget recompute failed", e)
                    }
                }
        }
    }

    /** Forces a recompute (e.g. after connecting the bridge). */
    fun refresh() {
        tick.value++
    }

    /** Runs [block] on the EDT for each emission of [flow] until the returned job is cancelled or the project closes. */
    internal fun <T> collectOnEdt(flow: StateFlow<T>, block: (T) -> Unit): Job =
        cs.launch(Dispatchers.EDT) { flow.collect { block(it) } }

    private fun recompute(snapshots: Map<String, SessionSnapshot>, file: VirtualFile?) {
        val now = Instant.now()
        val settings = ClaudeStatSettings.getInstance()
        val ctxT = settings.contextThresholds
        val all = snapshots.values
        val root = projectRoot()

        val bridge = try {
            BridgeInstaller(ClaudePaths()).status()
        } catch (e: Exception) {
            LOG.debug("Bridge status unavailable", e)
            BridgeStatus.CONNECTED // don't nag when settings.json is unreadable
        }
        val overridden = root != null && ProjectOverrideDetector.overrides(root)

        // Tab's own sessionId first; the identity registry is only read when that id is unknown.
        val preferred = if (AirSessionResolver.isAirTab(file)) {
            AirSessionResolver.resolve(file, snapshots.keys) { null } ?: AirSessionResolver.resolve(file, snapshots.keys)
        } else {
            null
        }

        val current = root?.let { SessionSelector.select(all, it, preferred) }
        val others = root?.let { r ->
            SessionSelector.othersInProject(all, r, current)
                .filter { Duration.between(it.updatedAt, now) <= OTHER_SESSION_WINDOW }
        } ?: emptyList()
        val over = root?.let { SessionSelector.othersOverThreshold(others, it, current, ctxT.warn, now) } ?: emptyList()

        _context.value = WidgetText.context(current, others, over, ctxT, now, bridge, overridden)
        _limits.value = WidgetText.limits(LimitsResolver.resolve(all, now), settings.limitThresholds, now)
    }

    private fun projectRoot(): Path? = try {
        project.basePath?.let { Path.of(it) }
    } catch (_: InvalidPathException) {
        null
    }

    companion object {
        private const val TICK_MS = 60_000L
        private val LOG = logger<ProjectSessionTracker>()

        fun getInstance(project: Project): ProjectSessionTracker = project.service()
    }
}

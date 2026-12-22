package io.github.valeriisynenko.claudestat.ui

import com.intellij.openapi.application.EDT
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.fileEditor.FileEditorManagerEvent
import com.intellij.openapi.fileEditor.FileEditorManagerListener
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.ProjectManager
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.wm.ToolWindowManager
import java.awt.Component
import java.awt.KeyboardFocusManager
import java.beans.PropertyChangeListener
import javax.swing.SwingUtilities
import kotlinx.coroutines.job
import io.github.valeriisynenko.claudestat.air.AirIdentities
import io.github.valeriisynenko.claudestat.air.AirSessionResolver
import io.github.valeriisynenko.claudestat.bridge.BridgeInstaller
import io.github.valeriisynenko.claudestat.bridge.BridgeStatus
import io.github.valeriisynenko.claudestat.bridge.ProjectOverrideDetector
import io.github.valeriisynenko.claudestat.data.ClaudePaths
import io.github.valeriisynenko.claudestat.data.SessionSnapshot
import io.github.valeriisynenko.claudestat.data.SessionStore
import io.github.valeriisynenko.claudestat.data.SubagentInfo
import io.github.valeriisynenko.claudestat.data.SubagentScanner
import io.github.valeriisynenko.claudestat.logic.LimitsResolver
import io.github.valeriisynenko.claudestat.logic.OTHER_SESSION_WINDOW
import io.github.valeriisynenko.claudestat.logic.SessionSelector
import io.github.valeriisynenko.claudestat.settings.ClaudeStatSettings
import io.github.valeriisynenko.claudestat.terminal.TerminalTabTitles
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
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
        WidgetText.context(null, emptyList(), emptyList(), ClaudeStatSettings.getInstance().contextStops, Instant.now(), BridgeStatus.CONNECTED, false),
    )
    private val _fiveHour = MutableStateFlow(
        WidgetText.limit(LimitKind.FIVE_HOUR, null, null, ClaudeStatSettings.getInstance().limitStops, Instant.now()),
    )
    private val _sevenDay = MutableStateFlow(
        WidgetText.limit(LimitKind.SEVEN_DAY, null, null, ClaudeStatSettings.getInstance().limitStops, Instant.now()),
    )
    val context: StateFlow<IndicatorView> = _context
    val fiveHour: StateFlow<IndicatorView> = _fiveHour
    val sevenDay: StateFlow<IndicatorView> = _sevenDay

    /** Selected editor file, captured on the EDT by the listener; read by the recompute coroutine. */
    private val selectedFile = MutableStateFlow<VirtualFile?>(null)
    private val tick = MutableStateFlow(0L)
    /** True while the Terminal tool window has focus; captured on the EDT. */
    private val terminalFocused = MutableStateFlow(false)
    /** User-set Terminal tab names by shell pid; polled on the EDT. */
    private val tabTitles = MutableStateFlow<Map<Long, String>>(emptyMap())

    init {
        project.messageBus.connect(cs).subscribe(
            FileEditorManagerListener.FILE_EDITOR_MANAGER,
            object : FileEditorManagerListener {
                override fun selectionChanged(event: FileEditorManagerEvent) {
                    selectedFile.value = event.newFile
                }
            },
        )
        // Tool-window state events don't fire when you merely click into the Terminal, so watch keyboard focus itself.
        val focusListener = PropertyChangeListener { e ->
            val owner = e.newValue as? Component ?: return@PropertyChangeListener
            val terminal = ToolWindowManager.getInstance(project).getToolWindow(TERMINAL_TOOL_WINDOW_ID)?.component
            terminalFocused.value = terminal != null && SwingUtilities.isDescendingFrom(owner, terminal)
        }
        val kfm = KeyboardFocusManager.getCurrentKeyboardFocusManager()
        kfm.addPropertyChangeListener("permanentFocusOwner", focusListener)
        cs.coroutineContext.job.invokeOnCompletion { kfm.removePropertyChangeListener("permanentFocusOwner", focusListener) }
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
        // Renaming a tab fires no event we can subscribe to without the Terminal API, so poll the titles.
        cs.launch(Dispatchers.EDT) {
            while (true) {
                tabTitles.value = TerminalTabTitles.read(project)
                delay(TAB_TITLES_MS)
            }
        }
        cs.launch(Dispatchers.IO) {
            combine(service<SessionStore>().snapshots, selectedFile, terminalFocused, tabTitles, tick) { snaps, file, terminal, titles, _ ->
                Recompute(snaps, file, terminal, titles)
            }
                .collectLatest { (snaps, file, terminal, titles) ->
                    try {
                        recompute(withTabTitles(snaps, titles), file, terminal)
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
    internal fun <T> collectOnEdt(flow: Flow<T>, block: (T) -> Unit): Job =
        cs.launch(Dispatchers.EDT) { flow.collect { block(it) } }

    /** The session's subagents, scanned now and then every 2 s on a background thread, while collected. */
    internal fun subagents(dir: Path, agentDirs: List<Path>): Flow<List<SubagentInfo>> = flow {
        val scanner = SubagentScanner(dir, agentDirs)
        while (true) {
            emit(scanner.scan())
            delay(SUBAGENT_SCAN_MS)
        }
    }.flowOn(Dispatchers.IO).distinctUntilChanged()

    private data class Recompute(
        val snapshots: Map<String, SessionSnapshot>,
        val file: VirtualFile?,
        val terminalFocused: Boolean,
        val titles: Map<Long, String>,
    )

    /** A session running in a renamed Terminal tab takes the tab's name: Claude Code never learns of that rename. */
    private fun withTabTitles(snapshots: Map<String, SessionSnapshot>, titles: Map<Long, String>): Map<String, SessionSnapshot> {
        if (titles.isEmpty()) return snapshots
        return snapshots.mapValues { (_, s) ->
            s.pid?.let { TerminalTabTitles.titleFor(it, titles) }?.let { s.copy(sessionName = it) } ?: s
        }
    }

    private fun recompute(snapshots: Map<String, SessionSnapshot>, file: VirtualFile?, terminalFocused: Boolean) {
        val now = Instant.now()
        val settings = ClaudeStatSettings.getInstance()
        val ctxS = settings.contextStops
        val limS = settings.limitStops
        val all = snapshots.values
        val root = projectRoot()

        val bridge = try {
            BridgeInstaller(ClaudePaths()).status()
        } catch (e: Exception) {
            LOG.debug("Bridge status unavailable", e)
            BridgeStatus.CONNECTED // don't nag when settings.json is unreadable
        }
        val overridden = root != null && ProjectOverrideDetector.overrides(root)

        // Single resolve; the resolver reads the identity registry only when the tab's own sessionId is unknown.
        val preferred = if (AirSessionResolver.isAirTab(file)) AirSessionResolver.resolve(file, snapshots.keys) else null

        // Ownership check (filesystem canonicalisation) runs once per snapshot per recompute.
        val mine = root?.let { all.filter(SessionSelector.inProject(it)) } ?: emptyList()
        // Terminal focused → the session typed into there (not started by Air); otherwise follow the editor tab.
        val current = (if (terminalFocused) SessionSelector.selectTerminal(mine, AirIdentities.allSessionIds()) else null)
            ?: SessionSelector.selectAmong(mine, preferred)
        val others = SessionSelector.othersAmong(mine, current)
            .filter { Duration.between(it.updatedAt, now) <= OTHER_SESSION_WINDOW }
        val over = SessionSelector.overThreshold(others, ctxS.yellow, now)

        val display = settings.barDisplay
        val subagentsDir = if (settings.contextRows.subagents) current?.subagentsDir() else null
        _context.value = WidgetText.context(current, others, over, ctxS, now, bridge, overridden, settings.contextRows)
            .copy(
                display = display,
                subagentsDir = subagentsDir,
                agentDirs = if (subagentsDir != null) agentDirs(current) else emptyList(),
                subagentRows = settings.subagentRows,
            )
        val limits = LimitsResolver.resolve(all, now)
        _fiveHour.value = WidgetText.limit(LimitKind.FIVE_HOUR, limits.fiveHour, limits.updatedAt, limS, now).copy(display = display)
        _sevenDay.value = WidgetText.limit(LimitKind.SEVEN_DAY, limits.sevenDay, limits.updatedAt, limS, now).copy(display = display)
    }

    /** Custom agent definitions: the session's project `.claude/agents` first, then the user's. */
    private fun agentDirs(snap: SessionSnapshot?): List<Path> {
        val project = (snap?.projectDir ?: snap?.cwd)?.let {
            try {
                Path.of(it, ".claude", "agents")
            } catch (_: InvalidPathException) {
                null
            }
        }
        return listOfNotNull(project, ClaudePaths().claudeDir.resolve("agents"))
    }

    private fun projectRoot(): Path? = try {
        project.basePath?.let { Path.of(it) }
    } catch (_: InvalidPathException) {
        null
    }

    companion object {
        private const val TERMINAL_TOOL_WINDOW_ID = "Terminal"
        private const val TICK_MS = 60_000L
        private const val SUBAGENT_SCAN_MS = 2_000L
        private const val TAB_TITLES_MS = 2_000L
        private val LOG = logger<ProjectSessionTracker>()

        fun getInstance(project: Project): ProjectSessionTracker = project.service()

        /** Forces a recompute in every open project (after connect/disconnect or a settings change). */
        fun refreshAll() {
            for (p in ProjectManager.getInstance().openProjects) {
                if (!p.isDisposed) getInstance(p).refresh()
            }
        }
    }
}

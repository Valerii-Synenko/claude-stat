package io.github.valeriisynenko.claudestat.data

import com.intellij.openapi.components.Service
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.Instant

@Service(Service.Level.APP)
class SessionStore(cs: CoroutineScope) {
    private val scanner = SessionDirScanner(ClaudePaths().sessionsDir)
    private val _snapshots = MutableStateFlow<Map<String, SessionSnapshot>>(emptyMap())
    val snapshots: StateFlow<Map<String, SessionSnapshot>> = _snapshots

    init {
        cs.launch(Dispatchers.IO) {
            while (isActive) {
                try {
                    _snapshots.value = scanner.scan(_snapshots.value, Instant.now())
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                }
                delay(2000)
            }
        }
    }
}

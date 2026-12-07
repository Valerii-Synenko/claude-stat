package io.github.valeriisynenko.claudestat.air

import com.intellij.openapi.diagnostic.logger
import java.lang.reflect.Method
import java.util.concurrent.atomic.AtomicBoolean

const val AIR_TAB_FILE_CLASS = "com.intellij.air.thread.view.AgentThreadViewVirtualFile"

/** Resolves the Claude session id behind a JetBrains Air tab. Air is accessed by reflection only; never throws. */
object AirSessionResolver {
    private val warnedField = AtomicBoolean(false)
    private val warnedLookup = AtomicBoolean(false)

    fun isAirTab(file: Any?): Boolean {
        if (file == null) return false
        var c: Class<*>? = file.javaClass
        while (c != null) {
            if (isAirTabClassName(c.name)) return true
            c = c.superclass
        }
        return false
    }

    internal fun isAirTabClassName(name: String): Boolean = name == AIR_TAB_FILE_CLASS

    fun candidateIds(file: Any, lookup: (String) -> String? = AirIdentities::lookup): List<String> =
        candidates(file, lookup).toList()

    /** Lazy: [lookup] runs only if the tab's own `sessionId` was not accepted by the consumer. */
    private fun candidates(file: Any, lookup: (String) -> String?): Sequence<String> = sequence {
        val own = try {
            (readField(file, "sessionId") as? String)?.takeIf { it.isNotEmpty() }
        } catch (e: Throwable) {
            if (e is VirtualMachineError) throw e
            if (warnedField.compareAndSet(false, true)) logger<AirSessionResolver>().debug("Air candidate resolution failed", e)
            null
        }
        if (own != null) yield(own)
        val mapped = try {
            localSessionId(file)?.let { local ->
                try {
                    lookup(local)
                } catch (e: Throwable) {
                    if (e is VirtualMachineError) throw e
                    if (warnedLookup.compareAndSet(false, true)) logger<AirSessionResolver>().debug("Identity lookup failed", e)
                    null
                }
            }
        } catch (e: Throwable) {
            if (e is VirtualMachineError) throw e
            if (warnedField.compareAndSet(false, true)) logger<AirSessionResolver>().debug("Air candidate resolution failed", e)
            null
        }
        if (!mapped.isNullOrEmpty()) yield(mapped)
    }

    fun resolve(
        file: Any?,
        knownSessionIds: Set<String>,
        lookup: (String) -> String? = AirIdentities::lookup,
    ): String? {
        if (file == null) return null
        return candidates(file, lookup).firstOrNull { it in knownSessionIds }
    }

    private fun localSessionId(file: Any): String? {
        val flow = readField(file, "localSessionIdentities") ?: return null
        val v = stateValue(flow) ?: return null
        val id = readField(v, "localSessionId") ?: return null
        return id.toString().takeIf { it.isNotEmpty() }
    }

    private fun stateValue(flow: Any): Any? {
        val getter: Method? = try {
            flow.javaClass.methods.firstOrNull { it.name == "getValue" && it.parameterCount == 0 }
                ?.also { it.isAccessible = true }
        } catch (e: Throwable) {
            if (e is VirtualMachineError) throw e
            null
        }
        if (getter != null) {
            try {
                return getter.invoke(flow)
            } catch (e: Throwable) {
                if (e is VirtualMachineError) throw e
            }
        }
        return readField(flow, "_state\$volatile") ?: readField(flow, "value")
    }

    /** Declared field up the hierarchy, then a `getX` getter; null on any failure. */
    private fun readField(target: Any, name: String): Any? {
        try {
            var c: Class<*>? = target.javaClass
            while (c != null) {
                try {
                    val f = c.getDeclaredField(name)
                    f.isAccessible = true
                    return f.get(target)
                } catch (_: NoSuchFieldException) {
                    c = c.superclass
                }
            }
            val getter = "get" + name.replaceFirstChar { it.uppercase() }
            val m = target.javaClass.methods.firstOrNull { it.name == getter && it.parameterCount == 0 } ?: return null
            m.isAccessible = true
            return m.invoke(target)
        } catch (e: Throwable) {
            if (e is VirtualMachineError) throw e
            if (warnedField.compareAndSet(false, true)) logger<AirSessionResolver>().debug("Reflective read of '$name' failed", e)
            return null
        }
    }
}

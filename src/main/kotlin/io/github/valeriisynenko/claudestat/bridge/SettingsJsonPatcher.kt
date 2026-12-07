package io.github.valeriisynenko.claudestat.bridge

import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.Strictness
import com.google.gson.JsonElement
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.io.IOException
import java.io.StringReader
import com.intellij.openapi.util.SystemInfo
import java.nio.file.Path

enum class BridgeStatus { NOT_CONNECTED, CONNECTED, REPLACED_EXTERNALLY }

object SettingsJsonPatcher {
    class InvalidSettings(cause: Throwable) : Exception(cause)

    private val gson = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()

    private fun parseRoot(settingsJson: String?): JsonObject {
        val text = settingsJson?.removePrefix("\uFEFF")
        if (text == null || text.isBlank()) return JsonObject()
        try {
            val reader = JsonReader(StringReader(text))
            reader.strictness = Strictness.LEGACY_STRICT // what setLenient(false) maps to
            val el = gson.getAdapter(JsonElement::class.java).read(reader)
            if (reader.peek() != JsonToken.END_DOCUMENT) throw IllegalStateException("trailing content")
            if (!el.isJsonObject) throw IllegalStateException("settings.json root is not an object")
            return el.asJsonObject
        } catch (e: JsonParseException) {
            throw InvalidSettings(e)
        } catch (e: IOException) {
            throw InvalidSettings(e)
        } catch (e: IllegalStateException) {
            throw InvalidSettings(e)
        }
    }

    fun statusLineOf(settingsJson: String?): JsonObject? {
        val v = parseRoot(settingsJson).get("statusLine") ?: return null
        if (v.isJsonNull) return null
        if (!v.isJsonObject) throw InvalidSettings(IllegalStateException("statusLine is not an object"))
        return v.asJsonObject
    }

    fun withStatusLine(settingsJson: String?, statusLine: JsonObject?): String {
        val root = parseRoot(settingsJson)
        if (statusLine == null) root.remove("statusLine") else root.add("statusLine", statusLine)
        return gson.toJson(root) + "\n"
    }
}

/** Command written into settings.json. Quoted so paths with spaces still run. */
fun bridgeCommand(script: Path, isWindows: Boolean = SystemInfo.isWindows): String {
    val p = if (isWindows) script.toString() else script.toAbsolutePath().toString()
    return if (isWindows) {
        "powershell -NoProfile -ExecutionPolicy Bypass -File \"${p.replace('\\', '/')}\""
    } else {
        "sh '${p.replace("'", "'\\''")}'"
    }
}

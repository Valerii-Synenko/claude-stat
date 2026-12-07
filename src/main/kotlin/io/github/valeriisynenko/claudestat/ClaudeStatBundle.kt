package io.github.valeriisynenko.claudestat

import com.intellij.DynamicBundle
import org.jetbrains.annotations.NonNls
import org.jetbrains.annotations.PropertyKey

@NonNls
private const val BUNDLE = "messages.ClaudeStatBundle"

object ClaudeStatBundle : DynamicBundle(ClaudeStatBundle::class.java, BUNDLE) {

    @JvmStatic
    fun message(@PropertyKey(resourceBundle = BUNDLE) key: String, vararg params: Any): String =
        getMessage(key, *params)
}

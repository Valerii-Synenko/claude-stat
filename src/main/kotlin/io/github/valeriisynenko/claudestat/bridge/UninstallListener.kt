package io.github.valeriisynenko.claudestat.bridge

import com.intellij.ide.plugins.DynamicPluginListener
import com.intellij.ide.plugins.IdeaPluginDescriptor
import com.intellij.openapi.diagnostic.logger
import io.github.valeriisynenko.claudestat.data.ClaudePaths

class UninstallListener : DynamicPluginListener {
    override fun beforePluginUnload(pluginDescriptor: IdeaPluginDescriptor, isUpdate: Boolean) {
        if (isUpdate || pluginDescriptor.pluginId.idString != PLUGIN_ID) return
        try {
            BridgeInstaller(ClaudePaths()).disconnect()
        } catch (e: Exception) {
            logger<UninstallListener>().warn("Failed to disconnect statusLine bridge on unload", e)
        }
    }

    companion object {
        const val PLUGIN_ID = "io.github.valeriisynenko.claudestat"
    }
}

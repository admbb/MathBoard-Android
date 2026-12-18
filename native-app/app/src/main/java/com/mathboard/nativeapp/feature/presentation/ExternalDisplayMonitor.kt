package com.mathboard.nativeapp.feature.presentation

import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.view.Display

/** Does not open a Presentation; ownership and start/stop remain with the caller. */
internal class ExternalDisplayMonitor(private val manager: DisplayManager, private val onChanged: (List<Display>) -> Unit) : AutoCloseable {
    private var registered = false
    private val listener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = publish()
        override fun onDisplayRemoved(displayId: Int) = publish()
        override fun onDisplayChanged(displayId: Int) = publish()
    }
    fun start() {
        if (registered) return
        registered = true
        manager.registerDisplayListener(listener, Handler(Looper.getMainLooper()))
        publish()
    }
    private fun publish() {
        if (registered) onChanged(manager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)
            .filter { it.displayId != Display.DEFAULT_DISPLAY && it.isValid })
    }
    override fun close() {
        if (!registered) return
        registered = false
        manager.unregisterDisplayListener(listener)
    }
}

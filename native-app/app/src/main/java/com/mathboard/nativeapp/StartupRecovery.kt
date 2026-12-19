package com.mathboard.nativeapp

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import java.io.File

internal fun android.app.Activity.showRecovery(detail: String, restart: (Boolean) -> Unit) {
    val pad = (24 * resources.displayMetrics.density).toInt()
    val panel = android.widget.LinearLayout(this).apply {
        orientation = android.widget.LinearLayout.VERTICAL
        setPadding(pad, pad, pad, pad)
    }
    fun label(value: String, size: Float) = android.widget.TextView(this).apply {
        text = value
        textSize = size
        setPadding(0, pad / 2, 0, pad / 2)
        panel.addView(this)
    }
    label("MathBoard · 启动恢复", 24f)
    label("可以先打开空白画布，再从书架选择笔记。兼容模式暂时关闭前缓冲和自动恢复上次页面。", 16f)
    fun option(title: String, safe: Boolean) {
        panel.addView(android.widget.Button(this).apply {
            text = title
            setOnClickListener { restart(safe) }
        })
    }
    option("兼容模式 · 打开空白画布", true)
    option("重试正常启动", false)
    panel.addView(android.widget.Button(this).apply {
        text = "复制诊断信息"
        setOnClickListener {
            val copied = runCatching {
                getSystemService(android.content.ClipboardManager::class.java)
                    .setPrimaryClip(android.content.ClipData.newPlainText("MathBoard 诊断信息", detail))
            }.isSuccess
            text = if (copied) "已复制诊断信息" else "复制失败，请长按下方文字"
        }
    })
    label(detail, 13f).setTextIsSelectable(true)
    setContentView(android.widget.ScrollView(this).apply { fitsSystemWindows = true; addView(panel) })
}

// Never include exception messages, note contents, paths or account identifiers.
internal fun startupTrace(error: Throwable): String = buildString {
    var cause: Throwable? = error
    repeat(5) {
        val current = cause ?: return@buildString
        appendLine(current.javaClass.name)
        current.stackTrace.take(12).forEach { appendLine("  at $it") }
        cause = current.cause
    }
}

internal fun timedReport(detail: String, timestamp: Long): String {
    if (timestamp <= 0L) return detail
    val time = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", java.util.Locale.ROOT)
        .format(java.util.Date(timestamp))
    return "发生时间  $time\n$detail"
}

internal class StartupRecovery(context: Context) {
    private val app = context.applicationContext
    private val report = File(app.noBackupFilesDir, "startup-error.txt")
    private val prefs = app.getSharedPreferences("launch_recovery", Context.MODE_PRIVATE)
    private var exitTime = 0L

    fun previous(): String? {
        val trace = runCatching {
            report.takeIf { it.isFile }?.let { timedReport(it.readText(), it.lastModified()) }
        }.getOrNull()
        if (Build.VERSION.SDK_INT < 30) return trace
        val exit = runCatching {
            app.getSystemService(ActivityManager::class.java)
                .getHistoricalProcessExitReasons(app.packageName, 0, 12)
                .firstOrNull { it.processName == app.packageName &&
                    it.reason in listOf(ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE,
                        ApplicationExitInfo.REASON_ANR) }
        }.getOrNull() ?: return trace
        exitTime = exit.timestamp
        if (trace != null) return trace
        if (exitTime <= prefs.getLong("handled", 0L) ||
            System.currentTimeMillis() - exitTime !in 0L..86_400_000L) return null
        val reason = when (exit.reason) {
            ApplicationExitInfo.REASON_CRASH_NATIVE -> "系统记录到原生进程崩溃"
            ApplicationExitInfo.REASON_ANR -> "系统记录到应用无响应"
            else -> "系统记录到应用异常退出"
        }
        return timedReport(reason, exitTime)
    }

    fun acknowledge() {
        report.delete()
        if (exitTime > 0) prefs.edit().putLong("handled", exitTime).apply()
    }

    fun watch() {
        val prior = Thread.getDefaultUncaughtExceptionHandler() ?: return
        if (prior is Reporter) return
        Thread.setDefaultUncaughtExceptionHandler(Reporter(report, prior))
    }

    private class Reporter(val file: File, val prior: Thread.UncaughtExceptionHandler) : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(thread: Thread, error: Throwable) {
            try { runCatching { file.writeText(startupTrace(error)) } }
            finally { prior.uncaughtException(thread, error) }
        }
    }
}

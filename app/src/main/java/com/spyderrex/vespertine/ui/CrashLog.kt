package com.spyderrex.vespertine.ui

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Writes any crash to a file so the next launch can show it. */
object CrashLog {
    private var file: File? = null
    private var version = "?"
    @Volatile private var recordedNonFatal = false

    fun install(ctx: Context) {
        file = File(ctx.filesDir, "crash.txt")
        version = try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "?" } catch (_: Exception) { "?" }
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            write("CRASH", t.name, e)
            previous?.uncaughtException(t, e)
        }
    }

    /** Record an error that was caught and survived (only the first one per run). */
    fun nonFatal(where: String, e: Throwable) {
        if (recordedNonFatal) return
        recordedNonFatal = true
        write("CAUGHT in $where", Thread.currentThread().name, e)
    }

    private fun write(kind: String, thread: String, e: Throwable) {
        try {
            val sw = StringWriter()
            e.printStackTrace(PrintWriter(sw))
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
            val text = "Vespertine $version · $kind · thread $thread · $stamp\n" +
                "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}\n\n" + sw.toString().take(6000)
            file?.writeText(text)
        } catch (_: Throwable) {}
    }

    fun read(): String? = try { file?.takeIf { it.exists() }?.readText() } catch (_: Exception) { null }
    fun clear() { try { file?.delete() } catch (_: Exception) {} }
}

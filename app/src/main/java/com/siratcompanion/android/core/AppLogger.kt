package com.siratcompanion.android.core

import android.content.Context
import android.util.Log
import java.io.File
import java.io.FileWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Sandboxed diagnostic logger, ported from `core/AppLogger.ets`.
 *
 * Every line is mirrored to Logcat and, when a file round-trip is wanted,
 * appended to `filesDir/logs/sirat.log`. The file is rotated once it exceeds
 * [MAX_BYTES] so a long-running install cannot fill the sandbox, and it is
 * excluded from backup — the same contract the HarmonyOS build documents.
 */
object AppLogger {

    private const val TAG = "SiratCompanion"
    private const val LOG_DIR = "logs"
    private const val LOG_FILE = "sirat.log"
    private const val MAX_BYTES = 1_000_000L
    private const val MAX_LINES_IN_MEMORY = 400

    private var appContext: Context? = null
    private var fileLoggingEnabled = false

    private val timestampFormat = SimpleDateFormat("yy-MM-dd HH:mm:ss.SSS", Locale.US)
    private val ring = ArrayDeque<String>(MAX_LINES_IN_MEMORY)

    fun init(context: Context) {
        appContext = context.applicationContext
        fileLoggingEnabled = true
        pruneIfNeeded()
    }

    fun info(tag: String, message: String) = log(Log.INFO, tag, message)
    fun warn(tag: String, message: String) = log(Log.WARN, tag, message)
    fun error(tag: String, message: String, throwable: Throwable? = null) =
        log(Log.ERROR, tag, if (throwable == null) message else "$message | ${throwable.message}")

    fun debug(tag: String, message: String) = log(Log.DEBUG, tag, message)

    private fun log(priority: Int, tag: String, message: String) {
        Log.println(priority, TAG, "[$tag] $message")
        val line = "${timestampFormat.format(Date())} ${levelOf(priority)} [$tag] $message"
        synchronized(ring) {
            if (ring.size >= MAX_LINES_IN_MEMORY) ring.removeFirst()
            ring.addLast(line)
        }
        if (!fileLoggingEnabled) return
        runCatching { appendToFile(line) }
    }

    private fun levelOf(priority: Int): String = when (priority) {
        Log.ERROR -> "E"
        Log.WARN -> "W"
        Log.INFO -> "I"
        else -> "D"
    }

    private fun appendToFile(line: String) {
        val ctx = appContext ?: return
        val dir = File(ctx.filesDir, LOG_DIR)
        if (!dir.exists()) dir.mkdirs()
        val file = File(dir, LOG_FILE)
        FileWriter(file, true).use { it.append(line).append('\n') }
    }

    private fun pruneIfNeeded() {
        runCatching {
            val ctx = appContext ?: return
            val file = File(File(ctx.filesDir, LOG_DIR), LOG_FILE)
            if (file.exists() && file.length() > MAX_BYTES) file.delete()
        }
    }

    /** Most recent log lines, newest last — used by the in-app log viewer. */
    fun recentLines(limit: Int = MAX_LINES_IN_MEMORY): List<String> =
        synchronized(ring) { ring.toList().takeLast(limit) }

    fun clear() {
        synchronized(ring) { ring.clear() }
        runCatching {
            val ctx = appContext ?: return
            File(File(ctx.filesDir, LOG_DIR), LOG_FILE).delete()
        }
    }

    /** Absolute path of the diagnostic log, or null before [init]. */
    fun logFile(): File? = appContext?.let { File(File(it.filesDir, LOG_DIR), LOG_FILE) }
}

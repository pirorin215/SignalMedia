package com.signalmedia.app.log

import android.content.Context
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale

/**
 * アプリ内ログ蓄積・エクスポート。
 *
 * - [android.util.Log] と同等の API（[d]/[i]/[w]/[e]）で logcat にも同時出力する。
 * - 加えてプロセス内のリングバッファ（最大 [MAX_ENTRIES] 件）に蓄積し、
 *   [export] でタイムスタンプ付きテキストファイルに書き出せる。
 *
 * フィールドテスト中の再現困難な問題を、後からファイルで共有するために使う。
 * Service と UI の両方から呼ばれるため [synchronized] で保護する。
 */
object AppLogger {

    /** 保持する最大エントリ数。超過分は古い順に破棄。 */
    private const val MAX_ENTRIES = 3000

    private val buffer = ArrayDeque<LogEntry>()
    private val lock = Any()

    enum class Level(val label: String) {
        DEBUG("D"), INFO("I"), WARN("W"), ERROR("E")
    }

    data class LogEntry(
        val timestampMs: Long,
        val level: Level,
        val tag: String,
        val message: String,
    )

    fun d(tag: String, message: String) {
        add(Level.DEBUG, tag, message)
        Log.d(tag, message)
    }

    fun i(tag: String, message: String) {
        add(Level.INFO, tag, message)
        Log.i(tag, message)
    }

    fun w(tag: String, message: String, throwable: Throwable? = null) {
        add(Level.WARN, tag, message)
        if (throwable != null) Log.w(tag, message, throwable) else Log.w(tag, message)
    }

    fun e(tag: String, message: String, throwable: Throwable? = null) {
        add(Level.ERROR, tag, message)
        if (throwable != null) Log.e(tag, message, throwable) else Log.e(tag, message)
    }

    private fun add(level: Level, tag: String, message: String) {
        synchronized(lock) {
            while (buffer.size >= MAX_ENTRIES) buffer.pollFirst()
            buffer.addLast(LogEntry(System.currentTimeMillis(), level, tag, message))
        }
    }

    /** 現在蓄積中のエントリ（コピー）。 */
    fun entries(): List<LogEntry> = synchronized(lock) { buffer.toList() }

    /** 蓄積中のエントリ数。 */
    fun entryCount(): Int = synchronized(lock) { buffer.size }

    /** バッファをクリア。 */
    fun clear() {
        synchronized(lock) { buffer.clear() }
    }

    /**
     * バッファ内容を外部ファイルに書き出す。
     * app-specific external storage（`getExternalFilesDir/logs`）なので権限不要。
     *
     * @return 書き出したファイル。エントリ0件でも空ファイルを作る。
     */
    fun export(context: Context): File {
        val entries = entries()
        val dir = File(context.getExternalFilesDir(null), "logs").apply { mkdirs() }
        val nameFormat = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
        val file = File(dir, "signalmedia_${nameFormat.format(Date())}.log")
        val lineFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
        file.bufferedWriter().use { writer ->
            writer.appendLine("# SignalMedia log exported ${Date()}")
            writer.appendLine("# entries=${entries.size}")
            writer.appendLine()
            entries.forEach { e ->
                writer.appendLine(
                    "${lineFormat.format(Date(e.timestampMs))} ${e.level.label}/${e.tag}: ${e.message}"
                )
            }
        }
        return file
    }
}

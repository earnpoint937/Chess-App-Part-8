package com.example.domain.engine

import android.content.Context
import java.io.File
import java.io.FileWriter
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale

/**
 * Retains the last 200 engine event lines (page load, engine output, errors, console messages,
 * render process events, timeouts) in memory and in `filesDir/engine_log.txt` (bounded to max 200 KB).
 */
object EngineLog {
  private const val MAX_MEMORY_LINES = 200
  private const val MAX_FILE_SIZE_BYTES = 200 * 1024L // 200 KB
  private const val LOG_FILE_NAME = "engine_log.txt"

  private val memoryLog = ArrayDeque<String>(MAX_MEMORY_LINES)
  private val lock = Any()
  private var logFile: File? = null
  private val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)

  fun init(context: Context) {
    synchronized(lock) {
      logFile = File(context.filesDir, LOG_FILE_NAME)
      trimLogFileIfNeededLocked()
    }
    log("EngineLog initialized.")
  }

  fun log(message: String) {
    val timestamp = synchronized(dateFormat) { dateFormat.format(Date()) }
    val entry = "[$timestamp] $message"
    synchronized(lock) {
      if (memoryLog.size >= MAX_MEMORY_LINES) {
        memoryLog.removeFirst()
      }
      memoryLog.addLast(entry)

      val file = logFile
      if (file != null) {
        runCatching {
          FileWriter(file, true).use { fw ->
            fw.write(entry)
            fw.write("\n")
          }
          if (file.length() > MAX_FILE_SIZE_BYTES) {
            trimLogFileIfNeededLocked()
          }
        }
      }
    }
  }

  private fun trimLogFileIfNeededLocked() {
    val file = logFile ?: return
    if (file.exists() && file.length() > MAX_FILE_SIZE_BYTES) {
      runCatching {
        val lines = memoryLog.toList()
        file.writeText(lines.joinToString("\n") + "\n")
      }
    }
  }

  fun getLineCount(): Int {
    synchronized(lock) {
      return memoryLog.size
    }
  }

  fun getLastLines(count: Int): List<String> {
    synchronized(lock) {
      return memoryLog.toList().takeLast(count)
    }
  }

  fun getFormattedLog(): String {
    synchronized(lock) {
      return if (memoryLog.isEmpty()) {
        "No engine log events recorded."
      } else {
        memoryLog.joinToString("\n")
      }
    }
  }
}


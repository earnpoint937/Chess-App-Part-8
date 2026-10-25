package com.example

import android.app.Application
import android.os.Build
import com.example.domain.engine.EngineLog
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ChessAnalysisApplication : Application() {
  override fun onCreate() {
    super.onCreate()
    EngineLog.init(this)
    setupUncaughtExceptionHandler()
  }

  private fun setupUncaughtExceptionHandler() {
    val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
      try {
        val crashFile = File(filesDir, "last_crash")
        val sw = StringWriter()
        val pw = PrintWriter(sw)
        throwable.printStackTrace(pw)
        val stackTrace = sw.toString()

        val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.US)
        val timeStr = dateFormat.format(Date())
        val appVersion = try {
          @Suppress("DEPRECATION")
          packageManager.getPackageInfo(packageName, 0).versionName ?: "1.0"
        } catch (_: Throwable) {
          "1.0"
        }
        val androidVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
        val deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}".trim()

        val report = buildString {
          appendLine("=== Uncaught Crash Report ===")
          appendLine("Time: $timeStr")
          appendLine("Thread: ${thread.name} (id=${thread.id})")
          appendLine("App Version: $appVersion")
          appendLine("Android Version: $androidVersion")
          appendLine("Device Model: $deviceModel")
          appendLine()
          appendLine("Stack Trace:")
          appendLine(stackTrace)
        }
        crashFile.writeText(report)
        EngineLog.log("CRASH: Uncaught exception on ${thread.name}: ${throwable.message}")
      } catch (_: Throwable) {
        // never crash inside the handler
      } finally {
        previousHandler?.uncaughtException(thread, throwable)
      }
    }
  }

  companion object {
    fun getCrashReport(context: android.content.Context): String? {
      return try {
        val file = File(context.filesDir, "last_crash")
        if (file.exists() && file.length() > 0) {
          file.readText()
        } else {
          val legacy = File(context.filesDir, "last_crash.txt")
          if (legacy.exists() && legacy.length() > 0) legacy.readText() else null
        }
      } catch (_: Throwable) {
        null
      }
    }

    fun deleteCrashReport(context: android.content.Context) {
      try {
        val file = File(context.filesDir, "last_crash")
        if (file.exists()) file.delete()
        val legacy = File(context.filesDir, "last_crash.txt")
        if (legacy.exists()) legacy.delete()
      } catch (_: Throwable) {}
    }
  }
}


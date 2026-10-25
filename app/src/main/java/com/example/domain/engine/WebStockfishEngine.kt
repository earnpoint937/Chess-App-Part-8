package com.example.domain.engine

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewAssetLoader
import org.json.JSONObject
import java.io.IOException
import java.util.ArrayDeque
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class AndroidBridge(
  private val onLine: (String) -> Unit,
  private val onError: (String) -> Unit,
  private val onReady: () -> Unit = {},
) {
  @JavascriptInterface
  fun onEngineLine(line: String) {
    onLine(line)
  }

  @JavascriptInterface
  fun onEngineError(error: String) {
    onError(error)
  }

  @JavascriptInterface
  fun onEngineReady() {
    onReady()
  }
}

/**
 * UciProcess implementation backed by an invisible Android WebView loading Stockfish 19 Lite
 * (single-threaded WebAssembly) via WebViewAssetLoader from
 * `https://appassets.androidplatform.net/assets/engine/stockfish_worker.html`.
 */
class WebStockfishProcess(
  private val context: Context,
  private val onFatalError: (String) -> Unit = {},
) : UciProcess {
  private val mainHandler = Handler(Looper.getMainLooper())
  private val incomingLines = LinkedBlockingQueue<String>()
  private val recentLines = ArrayDeque<String>(16)
  val pageLoadedLatch = CountDownLatch(1)
  val engineReadyLatch = CountDownLatch(1)

  @Volatile
  private var alive = true

  var webView: WebView? = null
    private set

  @Volatile
  var lastError: String? = null
    private set

  override val isAlive: Boolean
    get() = alive

  override val exitCodeOrNull: Int?
    get() = if (!alive) -1 else null

  override val recentOutputTail: String
    get() = synchronized(recentLines) { recentLines.joinToString("\n") }

  fun awaitPageLoaded(timeoutMs: Long): Boolean {
    return pageLoadedLatch.await(timeoutMs, TimeUnit.MILLISECONDS)
  }

  fun awaitEngineReady(timeoutMs: Long): Boolean {
    return engineReadyLatch.await(timeoutMs, TimeUnit.MILLISECONDS)
  }

  @SuppressLint("SetJavaScriptEnabled")
  fun initWebView() {
    val wv = WebView(context.applicationContext)
    webView = wv

    val assetLoader = WebViewAssetLoader.Builder()
      .setDomain("appassets.androidplatform.net")
      .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context.applicationContext))
      .build()

    val settings = wv.settings
    settings.javaScriptEnabled = true
    settings.allowFileAccess = false
    settings.allowContentAccess = false
    settings.databaseEnabled = false
    settings.domStorageEnabled = false
    settings.setGeolocationEnabled(false)

    wv.webChromeClient = object : WebChromeClient() {
      override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
        consoleMessage?.let {
          val msg = "Stockfish 19 Lite console [${it.messageLevel()}]: ${it.message()} (${it.sourceId()}:${it.lineNumber()})"
          EngineLog.log(msg)
        }
        return true
      }
    }

    wv.webViewClient = object : WebViewClient() {
      override fun onPageFinished(view: WebView?, url: String?) {
        super.onPageFinished(view, url)
        EngineLog.log("Stockfish 19 Lite host page loaded: $url")
        pageLoadedLatch.countDown()
      }

      override fun shouldInterceptRequest(
        view: WebView?,
        request: WebResourceRequest?,
      ): WebResourceResponse? {
        val url = request?.url ?: return null
        val response = assetLoader.shouldInterceptRequest(url)
        val path = url.path.orEmpty()
        if (response != null) {
          if (path.endsWith(".wasm", ignoreCase = true)) {
            response.mimeType = "application/wasm"
          } else if (path.endsWith(".js", ignoreCase = true)) {
            response.mimeType = "text/javascript"
          }
        }
        return response
      }

      override fun onRenderProcessGone(
        view: WebView?,
        detail: RenderProcessGoneDetail?,
      ): Boolean {
        val didCrash = detail?.didCrash() ?: false
        val priority = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
          detail?.rendererPriorityAtExit() ?: -1
        } else {
          -1
        }
        EngineLog.log("Stockfish 19 Lite onRenderProcessGone: didCrash=$didCrash, priority=$priority")
        alive = false
        incomingLines.clear()
        mainHandler.post {
          try {
            webView?.destroy()
            webView = null
          } catch (_: Throwable) {}
        }
        val reason = "Stockfish 19 Lite WebView process stopped (crash or out of memory)"
        lastError = reason
        onFatalError(reason)
        return true
      }

      override fun onReceivedError(
        view: WebView?,
        request: WebResourceRequest?,
        error: WebResourceError?,
      ) {
        if (request?.isForMainFrame == true) {
          val desc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            error?.description?.toString() ?: "Unknown web error"
          } else {
            "Web error"
          }
          val err = "Stockfish 19 Lite page error: $desc"
          EngineLog.log(err)
          lastError = err
          onFatalError(err)
        }
      }
    }

    wv.addJavascriptInterface(
      AndroidBridge(
        onLine = { line ->
          EngineLog.log("LITE OUT: $line")
          incomingLines.offer(line)
        },
        onError = { err ->
          val fullErr = "Stockfish 19 Lite error: $err"
          EngineLog.log("LITE ERR: $fullErr")
          lastError = fullErr
          onFatalError(fullErr)
        },
        onReady = {
          EngineLog.log("Stockfish 19 Lite WASM engine ready signal received from host page")
          engineReadyLatch.countDown()
        },
      ),
      "AndroidBridge",
    )

    EngineLog.log("Loading Stockfish 19 Lite host page: https://appassets.androidplatform.net/assets/engine/stockfish_worker.html")
    wv.loadUrl("https://appassets.androidplatform.net/assets/engine/stockfish_worker.html")
  }

  @Throws(IOException::class)
  override fun sendCommand(command: String) {
    if (!alive) {
      throw IOException("Stockfish 19 Lite process is not alive.")
    }
    EngineLog.log("LITE IN: $command")
    mainHandler.post {
      val wv = webView
      if (alive && wv != null) {
        val escaped = JSONObject.quote(command)
        wv.evaluateJavascript("window.sendCommand($escaped);", null)
      }
    }
  }

  @Throws(IOException::class)
  override fun readLine(): String? {
    while (alive || !incomingLines.isEmpty()) {
      val line = try {
        incomingLines.poll(100, TimeUnit.MILLISECONDS)
      } catch (_: InterruptedException) {
        null
      }
      if (line != null) {
        synchronized(recentLines) {
          if (recentLines.size >= 16) recentLines.removeFirst()
          recentLines.addLast(line)
        }
        return line
      }
      if (!alive && incomingLines.isEmpty()) {
        return null
      }
    }
    return null
  }

  override fun destroy() {
    alive = false
    incomingLines.clear()
    val wv = webView
    webView = null
    if (wv != null) {
      val latch = CountDownLatch(1)
      val destroyTask = Runnable {
        try {
          wv.removeJavascriptInterface("AndroidBridge")
          wv.stopLoading()
          wv.loadUrl("about:blank")
          wv.clearHistory()
          wv.destroy()
        } catch (t: Throwable) {
          EngineLog.log("Error destroying Stockfish 19 Lite WebView: ${t.message}")
        } finally {
          latch.countDown()
        }
      }
      if (Looper.myLooper() == Looper.getMainLooper()) {
        destroyTask.run()
      } else {
        mainHandler.post(destroyTask)
        try {
          latch.await(2, TimeUnit.SECONDS)
        } catch (_: InterruptedException) {}
      }
    }
  }
}

class WebStockfishProcessLauncher(
  private val context: Context?,
  private val onFatalError: (String) -> Unit = {},
) : UciProcessLauncher {

  companion object {
    fun checkAssets(context: Context): Result<Unit> = runCatching {
      context.assets.open("engine/stockfish-19-lite-single.js").use { }
      context.assets.open("engine/stockfish-19-lite-single.wasm").use { }
      context.assets.open("engine/stockfish_worker.html").use { }
    }
  }

  override fun launch(): UciProcess {
    val ctx = context
      ?: throw IOException("Context is unavailable for Stockfish 19 Lite web engine.")

    val assetCheck = checkAssets(ctx)
    if (assetCheck.isFailure) {
      val msg = "Stockfish 19 Lite assets missing or unreadable: ${assetCheck.exceptionOrNull()?.message}"
      EngineLog.log(msg)
      throw IOException(msg)
    }

    val latch = CountDownLatch(1)
    var error: Throwable? = null
    var process: WebStockfishProcess? = null

    val handler = Handler(Looper.getMainLooper())
    handler.post {
      try {
        val p = WebStockfishProcess(ctx, onFatalError)
        p.initWebView()
        process = p
      } catch (t: Throwable) {
        error = t
      } finally {
        latch.countDown()
      }
    }

    try {
      if (!latch.await(10, TimeUnit.SECONDS)) {
        throw IOException("Timed out initializing WebView on main thread (10s limit).")
      }
    } catch (e: InterruptedException) {
      throw IOException("Interrupted while waiting for WebView initialization", e)
    }

    error?.let {
      throw IOException("Failed to initialize Stockfish 19 Lite WebView: ${it.message}", it)
    }

    return process ?: throw IOException("WebStockfishProcess is null after initialization.")
  }
}

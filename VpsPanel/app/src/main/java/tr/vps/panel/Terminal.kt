package tr.vps.panel

import android.annotation.SuppressLint
import android.util.Base64
import android.webkit.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.jcraft.jsch.ChannelShell
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel

private class Bridge {
    val keys = Channel<String>(128)
    @Volatile var cols = 80
    @Volatile var rows = 24

    @JavascriptInterface
    fun input(s: String) {
        keys.trySend(s)
    }

    @JavascriptInterface
    fun size(w: Int, h: Int) {
        cols = w.coerceIn(10, 500)
        rows = h.coerceIn(3, 200)
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun Terminal(h: Host, expanded: Boolean, toggleSize: () -> Unit) {
    val bridge = remember(h) { Bridge() }
    var web by remember { mutableStateOf<WebView?>(null) }
    var ready by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Bağlanıyor…") }
    var attempt by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        Row {
            TextButton(onClick = toggleSize) { Text(if (expanded) "Küçült" else "Tam ekran") }
            TextButton(onClick = { attempt++ }) { Text("Bağlan") }
            TextButton(onClick = { bridge.input("\u0003") }) { Text("Ctrl+C") }
            TextButton(onClick = { bridge.input("\t") }) { Text("Tab") }
        }
        Text(status)
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    web = this
                    settings.javaScriptEnabled = true
                    settings.blockNetworkLoads = true
                    settings.allowContentAccess = false
                    addJavascriptInterface(bridge, "Bridge")
                    webViewClient =
                        object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView,
                                request: WebResourceRequest,
                            ) = true

                            override fun onPageFinished(view: WebView, url: String) {
                                ready = true
                            }
                        }
                    loadUrl("file:///android_asset/terminal.html")
                }
            },
        )
    }
    DisposableEffect(Unit) {
        onDispose {
            web?.removeJavascriptInterface("Bridge")
            web?.destroy()
        }
    }
    LaunchedEffect(h, ready, attempt) {
        if (!ready) return@LaunchedEffect
        status = "Bağlanıyor…"
        try {
            withContext(Dispatchers.IO) {
                val s = session(h)
                try {
                    val c = s.openChannel("shell") as ChannelShell
                    c.setPtyType("xterm-256color", bridge.cols, bridge.rows, 0, 0)
                    val output = c.inputStream
                    val input = c.outputStream
                    c.connect(8000)
                    withContext(Dispatchers.Main) { status = h.user + "@" + h.address }
                    var width = bridge.cols
                    var height = bridge.rows
                    val buf = ByteArray(8192)
                    while (isActive) {
                        if (width != bridge.cols || height != bridge.rows) {
                            width = bridge.cols
                            height = bridge.rows
                            c.setPtySize(width, height, 0, 0)
                        }
                        while (true) {
                            val key = bridge.keys.tryReceive().getOrNull() ?: break
                            input.write(key.toByteArray())
                            input.flush()
                        }
                        if (output.available() > 0) {
                            val n = output.read(buf)
                            if (n > 0) {
                                val b64 = Base64.encodeToString(buf, 0, n, Base64.NO_WRAP)
                                withContext(Dispatchers.Main) {
                                    web?.evaluateJavascript("receive('$b64')", null)
                                }
                            }
                        } else if (c.isClosed) break else delay(25)
                    }
                } finally {
                    s.disconnect()
                }
            }
            status = "Oturum kapandı"
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            status = e.localizedMessage ?: "SSH hatası"
        }
    }
}

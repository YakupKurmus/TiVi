package com.tivi.mobile

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.webkit.WebViewAssetLoader
import org.json.JSONArray
import org.json.JSONObject

data class QueueItem(
    val url: String,
    val title: String,
    val subtitle: String,
    val group: String,
    val logo: String,
    val isFavorite: Boolean,
    val isLive: Boolean,
    val itemId: String,
    val episodeId: String,
    val startPosition: Double
)

data class PlaybackPayload(
    val url: String,
    val title: String,
    val subtitle: String,
    val isLive: Boolean,
    val playerEngine: String,
    val currentIndex: Int,
    val startPosition: Double,
    val queue: List<QueueItem>
)

object PlaybackPayloadStore {
    @Volatile
    var current: PlaybackPayload? = null
}

class MainActivity : ComponentActivity() {
    private lateinit var webView: WebView

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
            }
        }

        val assetLoader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()

        webView = WebView(this).apply {
            setBackgroundColor(Color.BLACK)
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                mediaPlaybackRequiresUserGesture = false
                mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                allowFileAccess = true
                useWideViewPort = true
                loadWithOverviewMode = true
            }
            addJavascriptInterface(AndroidBridge(), "AndroidNative")
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                    return assetLoader.shouldInterceptRequest(request.url)
                }
            }
        }

        setContentView(webView)
        webView.loadUrl("https://appassets.androidplatform.net/assets/webapp/index.html")

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webView.canGoBack()) {
                    webView.goBack()
                } else {
                    moveTaskToBack(true)
                }
            }
        })
    }

    private inner class AndroidBridge {
        @JavascriptInterface
        fun play(rawJson: String) {
            val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return
            val url = root.optString("url", "").trim()
            if (url.isEmpty()) return
            val title = root.optString("title", "TiVi")
            val subtitle = root.optString("subtitle", "")
            val isLive = root.optBoolean("live", false)
            val playerEngine = root.optString("playerEngine", "ksplayer")
            val currentIndex = root.optInt("currentIndex", 0)
            val startPos = root.optDouble("startPosition", 0.0)

            val qArr: JSONArray = root.optJSONArray("queue") ?: JSONArray()
            val queue = ArrayList<QueueItem>(qArr.length())
            for (i in 0 until qArr.length()) {
                val obj = qArr.optJSONObject(i) ?: continue
                val qUrl = obj.optString("url", "").trim()
                if (qUrl.isEmpty()) continue
                queue.add(
                    QueueItem(
                        url = qUrl,
                        title = obj.optString("title", title),
                        subtitle = obj.optString("subtitle", ""),
                        group = obj.optString("group", "Allgemein"),
                        logo = obj.optString("logo", ""),
                        isFavorite = obj.optBoolean("isFavorite", false),
                        isLive = obj.optBoolean("live", isLive),
                        itemId = obj.optString("itemId", ""),
                        episodeId = obj.optString("episodeId", ""),
                        startPosition = obj.optDouble("startPosition", 0.0)
                    )
                )
            }

            PlaybackPayloadStore.current = PlaybackPayload(
                url = url,
                title = title,
                subtitle = subtitle,
                isLive = isLive,
                playerEngine = playerEngine,
                currentIndex = if (currentIndex in queue.indices) currentIndex else 0,
                startPosition = startPos,
                queue = queue
            )

            runOnUiThread {
                startActivity(Intent(this@MainActivity, PlayerActivity::class.java))
            }
        }
    }
}

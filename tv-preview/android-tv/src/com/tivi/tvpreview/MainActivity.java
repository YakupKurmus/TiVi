package com.tivi.tvpreview;

import android.app.Activity;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

/** Offline UI bundle on an HTTPS asset origin. No JavaScript bridge and no credentials in the APK. */
public class MainActivity extends Activity {
    private WebView web;
    private static final String HOST = "appassets.androidplatform.net";
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        web = new WebView(this);
        web.setBackgroundColor(0xff101a25);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setMediaPlaybackRequiresUserGesture(false);
        web.getSettings().setAllowFileAccess(false);
        web.getSettings().setAllowContentAccess(false);
        web.getSettings().setUserAgentString(web.getSettings().getUserAgentString() + " TiViAndroidTV/1.8.0");
        web.setWebChromeClient(new WebChromeClient());
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                return !HOST.equals(req.getUrl().getHost());
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest req) {
                if (!HOST.equals(req.getUrl().getHost())) return null;
                String name = req.getUrl().getPath();
                if (name == null || name.contains("..")) return null;
                if (name.equals("/")) name = "/index.html";
                try {
                    String mime = name.endsWith(".js") ? "application/javascript" : name.endsWith(".css") ? "text/css" : name.endsWith(".html") ? "text/html" : "application/octet-stream";
                    InputStream stream = getAssets().open(name.substring(1));
                    Map<String, String> headers = new HashMap<>();
                    headers.put("Content-Security-Policy", "default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' https: http: data:; connect-src 'self' https: http:; media-src https: http: blob:; worker-src 'self' blob:");
                    return new WebResourceResponse(mime, "UTF-8", 200, "OK", headers, stream);
                } catch (Exception ignored) { return new WebResourceResponse("text/plain", "UTF-8", 404, "Not found", new HashMap<String,String>(), null); }
            }
        });
        setContentView(web);
        web.loadUrl("https://" + HOST + "/index.html");
        web.requestFocus();
    }
    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        String key;
        switch (event.getKeyCode()) {
            case KeyEvent.KEYCODE_DPAD_UP: key = "ArrowUp"; break;
            case KeyEvent.KEYCODE_DPAD_DOWN: key = "ArrowDown"; break;
            case KeyEvent.KEYCODE_DPAD_LEFT: key = "ArrowLeft"; break;
            case KeyEvent.KEYCODE_DPAD_RIGHT: key = "ArrowRight"; break;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: key = "Enter"; break;
            case KeyEvent.KEYCODE_BACK: case KeyEvent.KEYCODE_ESCAPE: key = "Escape"; break;
            case KeyEvent.KEYCODE_CHANNEL_UP: key = "ChannelUp"; break;
            case KeyEvent.KEYCODE_CHANNEL_DOWN: key = "ChannelDown"; break;
            default: return super.dispatchKeyEvent(event);
        }
        final String jsKey = key;
        final boolean down = event.getAction() == KeyEvent.ACTION_DOWN;
        final boolean repeat = event.getRepeatCount() > 0;
        if (web != null) web.evaluateJavascript("window.tiviRemote && window.tiviRemote('" + jsKey + "'," + down + "," + repeat + ")", null);
        return true;
    }
    @Override protected void onPause() { super.onPause(); if (web != null) { web.onPause(); web.evaluateJavascript("document.querySelectorAll('video').forEach(v=>v.pause())", null); } }
    @Override protected void onResume() { super.onResume(); if (web != null) web.onResume(); }
    @Override protected void onDestroy() { if (web != null) web.destroy(); super.onDestroy(); }
}

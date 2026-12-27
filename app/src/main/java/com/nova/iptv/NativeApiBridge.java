package com.nova.iptv;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class NativeApiBridge {
    private final Context context;
    private final WebView webView;
    private final ExecutorService executor = Executors.newFixedThreadPool(4);
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public NativeApiBridge(Context context, WebView webView) {
        this.context = context;
        this.webView = webView;
    }

    @JavascriptInterface
    public void fetchApi(final String urlStr, final String requestId) {
        executor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                URL url = new URL(urlStr);
                String p = url.getProtocol();
                if (!p.equals("http") && !p.equals("https")) {
                    send(requestId, false, "Only http/https allowed");
                    return;
                }
                conn = (HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(25000);
                conn.setRequestProperty("Accept", "application/json");
                conn.setRequestProperty("User-Agent", "NOVA-IPTV/1.0 (Android)");
                int status = conn.getResponseCode();
                boolean ok = status >= 200 && status < 300;
                InputStream is = ok ? conn.getInputStream() : conn.getErrorStream();
                StringBuilder sb = new StringBuilder();
                if (is != null) {
                    try (BufferedReader br = new BufferedReader(
                            new InputStreamReader(is, StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = br.readLine()) != null) sb.append(line);
                    }
                }
                send(requestId, ok, ok ? sb.toString() : "HTTP " + status);
            } catch (Exception e) {
                send(requestId, false, e.getClass().getSimpleName() + ": " + e.getMessage());
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    @JavascriptInterface
    public void openPlayer(final String streamUrl, final String title) {
        mainHandler.post(() -> PlayerActivity.start(context, streamUrl, title));
    }

    private void send(String requestId, boolean ok, String body) {
        try {
            JSONObject obj = new JSONObject();
            obj.put("ok", ok);
            obj.put(ok ? "data" : "error", body);
            final String js = "window.__novaApiResponse && window.__novaApiResponse("
                    + JSONObject.quote(requestId) + "," + obj.toString() + ");";
            mainHandler.post(() -> webView.evaluateJavascript(js, null));
        } catch (Exception ignored) {}
    }

    public void shutdown() { executor.shutdownNow(); }
}

package com.hj.premiumadmin;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.ValueCallback;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.net.Uri;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ProgressBar;
import android.graphics.Color;

import com.google.firebase.messaging.FirebaseMessaging;
import org.json.JSONObject;

public class MainActivity extends Activity {
    private static final String ADMIN_URL = "https://hj-premium-market-production.up.railway.app/admin";
    private static final String PREFS = "hj_admin_push";
    private WebView web;
    private ProgressBar progress;
    private ValueCallback<Uri[]> filePathCallback;
    private static final int FILE_CHOOSER_REQUEST = 1001;
    private static final int NOTIFICATION_PERMISSION_REQUEST = 2001;

    public class AdminNativeBridge {
        @JavascriptInterface public String getBootMarker() {
            long bootTime = System.currentTimeMillis() - SystemClock.elapsedRealtime();
            return String.valueOf((bootTime / 60000L) * 60000L);
        }
        @JavascriptInterface public String getFcmToken() {
            return getSharedPreferences(PREFS, MODE_PRIVATE).getString("fcm_token", "");
        }
        @JavascriptInterface public void requestFcmToken() {
            fetchFcmToken();
        }
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(Color.rgb(16,24,39));
        getWindow().setNavigationBarColor(Color.rgb(16,24,39));
        requestNotificationPermission();
        FrameLayout root = new FrameLayout(this);
        web = new WebView(this);
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setIndeterminate(true);
        progress.setBackgroundColor(Color.rgb(213,173,104));
        root.addView(web, new FrameLayout.LayoutParams(-1,-1));
        FrameLayout.LayoutParams pp = new FrameLayout.LayoutParams(-1, dp(3));
        root.addView(progress, pp);
        setContentView(root);

        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setLoadsImagesAutomatically(true);
        settings.setSupportZoom(false);
        settings.setBuiltInZoomControls(false);
        settings.setDisplayZoomControls(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
        settings.setUserAgentString(settings.getUserAgentString() + " HJAdminAndroid/1.2.0");
        web.setBackgroundColor(Color.rgb(244,245,248));
        web.addJavascriptInterface(new AdminNativeBridge(), "HJAdminNative");
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onProgressChanged(WebView view, int value) {
                progress.setVisibility(value >= 100 ? View.GONE : View.VISIBLE);
            }
            @Override public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (filePathCallback != null) filePathCallback.onReceiveValue(null);
                filePathCallback = callback;
                Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("image/*");
                try {
                    startActivityForResult(Intent.createChooser(intent, "Выберите фотографию"), FILE_CHOOSER_REQUEST);
                } catch (Exception e) {
                    filePathCallback = null;
                    callback.onReceiveValue(null);
                    return false;
                }
                return true;
            }
        });
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri u = request.getUrl();
                if ("https".equals(u.getScheme()) && "hj-premium-market-production.up.railway.app".equals(u.getHost())) return false;
                return true;
            }
        });
        web.clearCache(false);
        web.loadUrl(resolveNotificationUrl(getIntent()));
        fetchFcmToken();
    }

    private void fetchFcmToken() {
        try {
            FirebaseMessaging.getInstance().getToken().addOnSuccessListener(token -> {
                if (token == null || token.trim().isEmpty()) return;
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString("fcm_token", token).apply();
                runOnUiThread(() -> {
                    if (web != null) {
                        String js = "window.hjAdminReceiveFcmToken && window.hjAdminReceiveFcmToken(" + JSONObject.quote(token) + ");";
                        web.evaluateJavascript(js, null);
                    }
                });
            });
        } catch (Exception ignored) { }
    }

    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, NOTIFICATION_PERMISSION_REQUEST);
        }
    }

    private String resolveNotificationUrl(Intent intent) {
        if (intent == null) return ADMIN_URL;
        String raw = intent.getStringExtra("url");
        if (raw == null) raw = intent.getStringExtra("hj_push_url");
        if (raw == null) raw = intent.getStringExtra("google.c.a.c_l");
        if (raw == null || raw.isEmpty()) return ADMIN_URL;
        if (raw.startsWith("/admin?tab=orders")) return ADMIN_URL + "?tab=orders";
        if (raw.startsWith("/admin?tab=messages")) return ADMIN_URL + "?tab=messages";
        return ADMIN_URL;
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        String target = resolveNotificationUrl(intent);
        if (web != null) web.loadUrl(target);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == FILE_CHOOSER_REQUEST) {
            if (filePathCallback != null) {
                Uri[] results = null;
                if (resultCode == RESULT_OK && data != null && data.getData() != null) results = new Uri[] { data.getData() };
                filePathCallback.onReceiveValue(results);
                filePathCallback = null;
            }
            return;
        }
        super.onActivityResult(requestCode, resultCode, data);
    }

    private int dp(int value) { return (int)(value * getResources().getDisplayMetrics().density + 0.5f); }

    @Override public void onBackPressed() {
        if (web != null && web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        if (web != null) web.saveState(out);
        super.onSaveInstanceState(out);
    }

    @Override protected void onDestroy() {
        if (web != null) { web.stopLoading(); web.destroy(); web = null; }
        super.onDestroy();
    }
}
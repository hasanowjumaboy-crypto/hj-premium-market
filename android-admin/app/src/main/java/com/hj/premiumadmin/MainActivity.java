package com.hj.premiumadmin;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import androidx.fragment.app.FragmentActivity;
import androidx.biometric.BiometricManager;
import androidx.biometric.BiometricPrompt;
import androidx.core.content.ContextCompat;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.RingtoneManager;
import android.media.AudioAttributes;
import android.net.Uri;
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
import android.view.View;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.graphics.Color;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

import com.google.firebase.messaging.FirebaseMessaging;
import org.json.JSONObject;
import java.util.concurrent.Executor;

public class MainActivity extends FragmentActivity {
    private static final String ADMIN_URL = "https://hj-premium-market-production.up.railway.app/admin";
    private static final String PREFS = "hj_admin_push";
    private static final String SOUND_KEY = "notification_sound_uri";
    private static final String AUTH_PREFS = "hj_admin_auth";
    private static final String AUTH_LOGGED_IN = "admin_logged_in";
    private static final String TOKEN_ALIAS = "hj_admin_saved_token";
    private static final String TOKEN_CIPHER = "admin_token_cipher";
    private static final String TOKEN_IV = "admin_token_iv";
    private static final String PASSWORD_ALIAS = "hj_admin_saved_password";
    private static final String PASSWORD_CIPHER = "admin_password_cipher";
    private static final String PASSWORD_IV = "admin_password_iv";
    private boolean needsAuthentication = true;
    private boolean authInProgress = false;
    private boolean initialUrlLoaded = false;
    private WebView web;
    private ProgressBar progress;
    private ValueCallback<Uri[]> filePathCallback;
    private static final int FILE_CHOOSER_REQUEST = 1001;
    private static final int NOTIFICATION_PERMISSION_REQUEST = 2001;
    private static final int SOUND_PICKER_REQUEST = 2002;

    public class AdminNativeBridge {
        @JavascriptInterface public String getBootMarker() {
            long bootTime = System.currentTimeMillis() - SystemClock.elapsedRealtime();
            return String.valueOf((bootTime / 60000L) * 60000L);
        }
        @JavascriptInterface public String getFcmToken() {
            return getSharedPreferences(PREFS, MODE_PRIVATE).getString("fcm_token", "");
        }
        @JavascriptInterface public void requestFcmToken() { fetchFcmToken(); }
        @JavascriptInterface public void onAdminLogin() {
            getSharedPreferences(AUTH_PREFS, MODE_PRIVATE).edit().putBoolean(AUTH_LOGGED_IN, true).apply();
            needsAuthentication = false;
        }
        @JavascriptInterface public void onAdminLogout() {
            getSharedPreferences(AUTH_PREFS, MODE_PRIVATE).edit().putBoolean(AUTH_LOGGED_IN, false).apply();
            needsAuthentication = true;
        }
        @JavascriptInterface public void saveAdminToken(String token) { saveEncryptedAdminToken(token); }
        @JavascriptInterface public void saveAdminPassword(String password) { saveEncryptedAdminPassword(password); }
        @JavascriptInterface public String getSavedAdminToken() { return readEncryptedAdminToken(); }
        @JavascriptInterface public void requestBiometricAuth() { runOnUiThread(() -> authenticateAdmin()); }
        @JavascriptInterface public void openNotificationSoundSettings() {
            runOnUiThread(() -> openSoundPicker());
        }
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(Color.rgb(16,24,39));
        getWindow().setNavigationBarColor(Color.rgb(16,24,39));
        requestNotificationPermission();
        needsAuthentication = !getSharedPreferences(AUTH_PREFS, MODE_PRIVATE).getBoolean(AUTH_LOGGED_IN, false);
        createNotificationChannel();
        FrameLayout root = new FrameLayout(this);
        web = new WebView(this);
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setIndeterminate(true);
        progress.setBackgroundColor(Color.rgb(213,173,104));
        root.addView(web, new FrameLayout.LayoutParams(-1,-1));
        FrameLayout.LayoutParams pp = new FrameLayout.LayoutParams(-1, dp(3));
        root.addView(progress, pp);

        TextView soundButton = new TextView(this);
        soundButton.setText("♫");
        soundButton.setTextColor(Color.WHITE);
        soundButton.setTextSize(23);
        soundButton.setGravity(Gravity.CENTER);
        soundButton.setBackgroundColor(Color.rgb(16,24,39));
        soundButton.setElevation(dp(8));
        FrameLayout.LayoutParams soundParams = new FrameLayout.LayoutParams(dp(46), dp(46), Gravity.TOP | Gravity.END);
        soundParams.setMargins(0, dp(10), dp(10), 0);
        root.addView(soundButton, soundParams);
        soundButton.setOnClickListener(v -> openSoundPicker());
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
        settings.setUserAgentString(settings.getUserAgentString() + " HJAdminAndroid/1.2.4");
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
                try { startActivityForResult(Intent.createChooser(intent, "Выберите фотографию"), FILE_CHOOSER_REQUEST); }
                catch (Exception e) { filePathCallback = null; callback.onReceiveValue(null); return false; }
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
        fetchFcmToken();
    }


    @Override protected void onStart() {
        super.onStart();
        if (web == null || initialUrlLoaded) return;
        initialUrlLoaded = true;
        web.loadUrl(resolveNotificationUrl(getIntent()));
    }

    @Override protected void onStop() {
        super.onStop();
    }

    private void authenticateAdmin() {
        if (authInProgress || isFinishing()) return;
        int authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG;
        int availability = BiometricManager.from(this).canAuthenticate(authenticators);
        if (availability != BiometricManager.BIOMETRIC_SUCCESS) {
            notifyBiometricError(availability == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED
                    ? "Отпечаток пальца не настроен на телефоне."
                    : "Вход по отпечатку сейчас недоступен.");
            return;
        }
        authInProgress = true;
        Executor executor = ContextCompat.getMainExecutor(this);
        BiometricPrompt prompt = new BiometricPrompt(this, executor, new BiometricPrompt.AuthenticationCallback() {
            @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                authInProgress = false;
                String savedPassword = readEncryptedAdminPassword();
                if (savedPassword.isEmpty()) {
                    notifyBiometricError("Сначала войдите по паролю один раз. После этого отпечаток будет открывать админку.");
                    return;
                }
                if (web != null) web.evaluateJavascript("window.hjAdminBiometricLogin && window.hjAdminBiometricLogin(" + JSONObject.quote(savedPassword) + ");", null);
            }
            @Override public void onAuthenticationError(int errorCode, CharSequence errString) {
                authInProgress = false;
                if (errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON && errorCode != BiometricPrompt.ERROR_USER_CANCELED && errorCode != BiometricPrompt.ERROR_CANCELED)
                    notifyBiometricError(errString == null ? "Не удалось проверить отпечаток. Попробуйте ещё раз." : errString.toString());
            }
            @Override public void onAuthenticationFailed() { }
        });
        BiometricPrompt.PromptInfo info = new BiometricPrompt.PromptInfo.Builder()
                .setTitle("Вход в AJ Admin")
                .setSubtitle("Приложите палец для входа")
                .setNegativeButtonText("Назад")
                .setAllowedAuthenticators(authenticators).build();
        prompt.authenticate(info);
    }

    private void notifyBiometricError(String message) {
        if (web != null) web.evaluateJavascript("window.hjAdminBiometricError && window.hjAdminBiometricError(" + JSONObject.quote(message) + ");", null);
    }

    private void saveEncryptedAdminToken(String token) {
        if (token == null || token.trim().isEmpty()) return;
        try {
            KeyStore ks = KeyStore.getInstance("AndroidKeyStore"); ks.load(null);
            SecretKey key;
            if (ks.containsAlias(TOKEN_ALIAS)) key = (SecretKey) ks.getKey(TOKEN_ALIAS, null);
            else {
                KeyGenerator gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
                gen.init(new KeyGenParameterSpec.Builder(TOKEN_ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setRandomizedEncryptionRequired(true).build());
                key = gen.generateKey();
            }
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.ENCRYPT_MODE, key);
            byte[] encrypted = cipher.doFinal(token.getBytes(StandardCharsets.UTF_8));
            getSharedPreferences(AUTH_PREFS, MODE_PRIVATE).edit()
                    .putString(TOKEN_CIPHER, Base64.encodeToString(encrypted, Base64.NO_WRAP))
                    .putString(TOKEN_IV, Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP)).apply();
        } catch (Exception ignored) { }
    }

    private void saveEncryptedAdminPassword(String password) {
        if (password == null || password.isEmpty()) return;
        try {
            KeyStore ks = KeyStore.getInstance("AndroidKeyStore"); ks.load(null);
            SecretKey key;
            if (ks.containsAlias(PASSWORD_ALIAS)) key = (SecretKey) ks.getKey(PASSWORD_ALIAS, null);
            else {
                KeyGenerator gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
                gen.init(new KeyGenParameterSpec.Builder(PASSWORD_ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setRandomizedEncryptionRequired(true).build());
                key = gen.generateKey();
            }
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.ENCRYPT_MODE, key);
            byte[] encrypted = cipher.doFinal(password.getBytes(StandardCharsets.UTF_8));
            getSharedPreferences(AUTH_PREFS, MODE_PRIVATE).edit()
                    .putString(PASSWORD_CIPHER, Base64.encodeToString(encrypted, Base64.NO_WRAP))
                    .putString(PASSWORD_IV, Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP)).apply();
        } catch (Exception ignored) { }
    }

    private String readEncryptedAdminPassword() {
        try {
            android.content.SharedPreferences prefs = getSharedPreferences(AUTH_PREFS, MODE_PRIVATE);
            String enc = prefs.getString(PASSWORD_CIPHER, ""), iv = prefs.getString(PASSWORD_IV, "");
            if (enc.isEmpty() || iv.isEmpty()) return "";
            KeyStore ks = KeyStore.getInstance("AndroidKeyStore"); ks.load(null);
            SecretKey key = (SecretKey) ks.getKey(PASSWORD_ALIAS, null); if (key == null) return "";
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)));
            return new String(cipher.doFinal(Base64.decode(enc, Base64.NO_WRAP)), StandardCharsets.UTF_8);
        } catch (Exception ignored) { return ""; }
    }

    private String readEncryptedAdminToken() {
        try {
            android.content.SharedPreferences prefs = getSharedPreferences(AUTH_PREFS, MODE_PRIVATE);
            String enc = prefs.getString(TOKEN_CIPHER, ""), iv = prefs.getString(TOKEN_IV, "");
            if (enc.isEmpty() || iv.isEmpty()) return "";
            KeyStore ks = KeyStore.getInstance("AndroidKeyStore"); ks.load(null);
            SecretKey key = (SecretKey) ks.getKey(TOKEN_ALIAS, null); if (key == null) return "";
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)));
            return new String(cipher.doFinal(Base64.decode(enc, Base64.NO_WRAP)), StandardCharsets.UTF_8);
        } catch (Exception ignored) { return ""; }
    }

    private void openSoundPicker() {
        try {
            Uri current = getSavedSoundUri();
            Intent intent = new Intent(RingtoneManager.ACTION_RINGTONE_PICKER);
            intent.putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION);
            intent.putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Выберите звук уведомлений AJ Admin");
            intent.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true);
            intent.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true);
            intent.putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, current);
            startActivityForResult(intent, SOUND_PICKER_REQUEST);
        } catch (Exception ignored) { }
    }

    private Uri getSavedSoundUri() {
        String saved = getSharedPreferences(PREFS, MODE_PRIVATE).getString(SOUND_KEY, null);
        return saved == null || saved.isEmpty() ? RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION) : Uri.parse(saved);
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        String sound = getSharedPreferences(PREFS, MODE_PRIVATE).getString(SOUND_KEY, "");
        String channelId = "hj_admin_orders_messages_" + Integer.toHexString(sound.hashCode());
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager == null || manager.getNotificationChannel(channelId) != null) return;
        Uri uri = sound == null || sound.isEmpty() ? RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION) : Uri.parse(sound);
        NotificationChannel channel = new NotificationChannel(channelId, "Заказы и сообщения AJ Admin", NotificationManager.IMPORTANCE_HIGH);
        channel.setDescription("Новые заказы и сообщения покупателей");
        channel.enableVibration(true);
        channel.setSound(uri, new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
        manager.createNotificationChannel(channel);
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString("active_channel_id", channelId).apply();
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
        if (raw == null || raw.isEmpty()) return ADMIN_URL;
        if (raw.startsWith("/admin?tab=orders")) return ADMIN_URL + "?tab=orders";
        if (raw.startsWith("/admin?tab=messages")) return ADMIN_URL + "?tab=messages";
        return ADMIN_URL;
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (web != null) web.loadUrl(resolveNotificationUrl(intent));
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == SOUND_PICKER_REQUEST) {
            if (resultCode == RESULT_OK && data != null) {
                Uri picked = data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI);
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString(SOUND_KEY, picked == null ? "" : picked.toString()).apply();
                createNotificationChannel();
            }
            return;
        }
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
        if (web != null) {
            web.evaluateJavascript("(function(){try{return window.hjAdminHandleBack&&window.hjAdminHandleBack()?'handled':'fallback'}catch(e){return 'fallback'}})()", value -> {
                if (!"\"handled\"".equals(value)) {
                    if (web != null && web.canGoBack()) web.goBack();
                    else finish();
                }
            });
            return;
        }
        super.onBackPressed();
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
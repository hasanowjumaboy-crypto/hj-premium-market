package com.hj.premiumadmin;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.media.RingtoneManager;
import android.media.AudioAttributes;
import android.net.Uri;
import android.os.Build;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;

public class AdminFirebaseMessagingService extends FirebaseMessagingService {
    private static final String PREFS = "hj_admin_push";

    @Override public void onNewToken(String token) {
        super.onNewToken(token);
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString("fcm_token", token).apply();
    }

    @Override public void onMessageReceived(RemoteMessage message) {
        super.onMessageReceived(message);
        String title = message.getData().get("title");
        String body = message.getData().get("body");
        if (title == null || title.isEmpty()) title = "HJ Admin";
        if (body == null || body.isEmpty()) body = "Новое событие в магазине";
        showNotification(title, body, message.getData().get("url"));
    }

    private void showNotification(String title, String body, String url) {
        String sound = getSharedPreferences(PREFS, MODE_PRIVATE).getString("notification_sound_uri", "");
        String channelId = "hj_admin_orders_messages_" + Integer.toHexString(sound.hashCode());
        createChannel(channelId, sound);
        Intent open = new Intent(this, MainActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        open.putExtra("url", url == null ? "/admin" : url);
        int requestCode = (int) (System.currentTimeMillis() & 0x0fffffff);
        PendingIntent pending = PendingIntent.getActivity(this, requestCode, open,
                PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, channelId)
                .setSmallIcon(R.drawable.admin_icon_fg)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setAutoCancel(true)
                .setContentIntent(pending);
        NotificationManagerCompat.from(this).notify(requestCode, builder.build());
    }

    private void createChannel(String channelId, String sound) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager manager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (manager == null || manager.getNotificationChannel(channelId) != null) return;
            Uri uri = sound == null || sound.isEmpty() ? RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION) : Uri.parse(sound);
            NotificationChannel channel = new NotificationChannel(channelId, "Заказы и сообщения AJ Admin", NotificationManager.IMPORTANCE_HIGH);
            channel.setDescription("Новые заказы и сообщения покупателей");
            channel.enableVibration(true);
            channel.setSound(uri, new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
            manager.createNotificationChannel(channel);
        }
    }
}
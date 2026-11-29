package com.hj.premiumadmin;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;

public class AdminFirebaseMessagingService extends FirebaseMessagingService {
    private static final String CHANNEL_ID = "hj_admin_orders_messages";

    @Override public void onNewToken(String token) {
        super.onNewToken(token);
        getSharedPreferences("hj_admin_push", MODE_PRIVATE).edit().putString("fcm_token", token).apply();
    }

    @Override public void onMessageReceived(RemoteMessage message) {
        super.onMessageReceived(message);
        RemoteMessage.Notification notice = message.getNotification();
        String title = notice != null && notice.getTitle() != null ? notice.getTitle() : "HJ Admin";
        String body = notice != null && notice.getBody() != null ? notice.getBody() : "Новое событие в магазине";
        String url = message.getData().get("url");
        showNotification(title, body, url);
    }

    private void showNotification(String title, String body, String url) {
        createChannel();
        Intent open = new Intent(this, MainActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        open.putExtra("url", url == null ? "/admin" : url);
        int requestCode = (int) (System.currentTimeMillis() & 0x0fffffff);
        PendingIntent pending = PendingIntent.getActivity(this, requestCode, open,
                PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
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

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "Заказы и сообщения AJ Admin", NotificationManager.IMPORTANCE_HIGH);
            channel.setDescription("Новые заказы и сообщения покупателей");
            NotificationManager manager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (manager != null) manager.createNotificationChannel(channel);
        }
    }
}
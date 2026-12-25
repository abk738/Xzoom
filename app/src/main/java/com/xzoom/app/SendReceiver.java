package com.xzoom.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.telephony.SmsManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;

public class SendReceiver extends BroadcastReceiver {
    static final String CHANNEL = "xzoom_messages";

    @Override
    public void onReceive(Context context, Intent intent) {
        String kind = intent.getStringExtra("kind");
        String to = intent.getStringExtra("to");
        String label = intent.getStringExtra("label");
        String text = intent.getStringExtra("text");
        int id = intent.getIntExtra("id", 0);
        removeJob(context, id);

        if ("sms".equals(kind)) {
            try {
                SmsManager sm = Build.VERSION.SDK_INT >= 31
                        ? context.getSystemService(SmsManager.class)
                        : SmsManager.getDefault();
                ArrayList<String> parts = sm.divideMessage(text);
                sm.sendMultipartTextMessage(to, null, parts, null, null);
                notify(context, id, "Xzoom sent your SMS", "To " + label + ": " + text, null);
            } catch (Exception e) {
                notify(context, id, "Xzoom could not send your SMS",
                        "To " + label + ": " + e.getMessage(), null);
            }
        } else {
            String digits = to.replace("+", "");
            Intent open = new Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://wa.me/" + digits + "?text=" + Uri.encode(text)));
            PendingIntent pi = PendingIntent.getActivity(context, id, open,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            notify(context, id, "Tap to send your WhatsApp to " + label, text, pi);
        }
    }

    private void notify(Context context, int id, String title, String body, PendingIntent pi) {
        NotificationManager nm =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(new NotificationChannel(
                    CHANNEL, "Scheduled messages", NotificationManager.IMPORTANCE_HIGH));
        }
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(context, CHANNEL)
                : new Notification.Builder(context);
        b.setSmallIcon(android.R.drawable.ic_dialog_email)
                .setContentTitle(title)
                .setContentText(body)
                .setAutoCancel(true);
        if (pi != null) b.setContentIntent(pi);
        nm.notify(id, b.build());
    }

    private void removeJob(Context context, int id) {
        try {
            SharedPreferences prefs = context.getSharedPreferences("xzoom", Context.MODE_PRIVATE);
            JSONArray old = new JSONArray(prefs.getString("jobs", "[]"));
            JSONArray keep = new JSONArray();
            for (int i = 0; i < old.length(); i++) {
                JSONObject o = old.getJSONObject(i);
                if (o.getInt("id") != id) keep.put(o);
            }
            prefs.edit().putString("jobs", keep.toString()).apply();
        } catch (Exception ignored) { }
    }
}

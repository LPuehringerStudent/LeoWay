package at.leoway.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

public class AlarmReceiver extends BroadcastReceiver {

  private static final String CHANNEL_ID = "leaveby_alarm";

  @Override
  public void onReceive(Context context, Intent intent) {
    long now = System.currentTimeMillis();
    long planned = AlarmStore.time(context);

    AlarmStore.setFired(context, now);
    AlarmStore.log(context, "FIRED, " + (now - planned) + " ms after planned time");

    NotificationManager manager =
      (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);

    Uri alarmSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
    if (alarmSound == null) {
      alarmSound = Settings.System.DEFAULT_NOTIFICATION_URI;
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      NotificationChannel channel = new NotificationChannel(
        CHANNEL_ID,
        "Leave-by alarm",
        NotificationManager.IMPORTANCE_HIGH
      );

      channel.setDescription("Alerts you when it is time to leave.");
      channel.setSound(
        alarmSound,
        new AudioAttributes.Builder()
          .setUsage(AudioAttributes.USAGE_ALARM)
          .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
          .build()
      );

      manager.createNotificationChannel(channel);
    }

    Intent openApp = new Intent(context, MainActivity.class);
    openApp.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);

    PendingIntent fullScreen = PendingIntent.getActivity(
      context,
      3,
      openApp,
      PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
    );

    Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
      ? new Notification.Builder(context, CHANNEL_ID)
      : new Notification.Builder(context)
      .setSound(alarmSound);

    Notification notification = builder
      .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
      .setContentTitle("Leave now")
      .setContentText("It's time to leave.")
      .setCategory(Notification.CATEGORY_ALARM)
      .setPriority(Notification.PRIORITY_MAX)
      .setFullScreenIntent(fullScreen, true)
      .setAutoCancel(true)
      .build();

    manager.notify(42, notification);
  }
}

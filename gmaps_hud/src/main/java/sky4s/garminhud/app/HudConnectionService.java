package sky4s.garminhud.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.IBinder;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.text.TextUtils;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;

public class HudConnectionService extends Service {
    private static final String TAG = HudConnectionService.class.getSimpleName();
    private static final String CHANNEL_ID = "hud_connection";
    private static final int NOTIFICATION_ID = 1001;
    private static final String NLS_ALERT_CHANNEL_ID = "nls_alert";
    private static final int NLS_ALERT_NOTIFICATION_ID = 1002;
    private static volatile boolean sRunning;
    private static volatile boolean sNlsAlertShown;
    private HudIdleClock mIdleClock;
    private HudCompass mCompass;

    public static boolean isRunning() {
        return sRunning;
    }

    public static boolean start(Context context) {
        try {
            ContextCompat.startForegroundService(
                    context, new Intent(context, HudConnectionService.class));
            return true;
        } catch (RuntimeException exception) {
            Log.w(TAG, "The HUD session could not be started from the background", exception);
            return false;
        }
    }

    public static void stop(Context context) {
        context.stopService(new Intent(context, HudConnectionService.class));
    }

    @Override
    public void onCreate() {
        super.onCreate();
        createNotificationChannel();

        try {
            ServiceCompat.startForeground(
                    this,
                    NOTIFICATION_ID,
                    createNotification(),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
        } catch (RuntimeException exception) {
            // Android 14+ throws SecurityException here when BLUETOOTH_CONNECT
            // is not held at promotion time (e.g. revoked before a boot start).
            // Degrade instead of crashing the process; sRunning stays false so
            // clients know the service is not up and can retry later.
            Log.w(TAG, "HUD foreground promotion was rejected", exception);
            stopSelf();
            return;
        }
        sRunning = true;

        // The grant can be revoked while the app is in the background and
        // navigation then fails silently: the listener receives nothing and
        // MainActivity's dialog never runs because the activity is never
        // opened. Surface it here, at service start, as a tappable alert.
        maybeAlertNotificationAccessLost(this);

        // The grant can also be ON while the listener is not actually bound:
        // after the app is killed the system sometimes never rebinds it, and
        // the only manual cure is toggling the access off and on again.
        // Do the same thing automatically: requestRebind() forces a fresh
        // bind, exactly what the toggle does.
        if (isNotificationListenerEnabled(this)
                && !NotificationMonitor.isListenerConnected()) {
            NotificationListenerService.requestRebind(
                    new ComponentName(this, NotificationMonitor.class));
        }

        HudSessionManager.getInstance(this).initialize();

        mIdleClock = new HudIdleClock(this);
        mIdleClock.start();

        mCompass = new HudCompass(this);
        mCompass.start();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        HudSessionManager.getInstance(this).initialize();
        // Sticky: if the process is killed (memory pressure, OEM battery
        // management), the system restarts the service and the HUD link
        // re-establishes without the user opening the app.
        return START_STICKY;
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        // Swiping the app out of Recents must not drop the HUD link: the
        // connection lives here, not in the activity. Only mute automatic
        // session restarts for the navigation already in progress.
        NotificationMonitor monitor = NotificationMonitor.getInstance();
        if (monitor != null) {
            monitor.suppressAutoStartForCurrentNavigation();
        }
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public void onDestroy() {
        sRunning = false;
        if (mIdleClock != null) {
            mIdleClock.stop();
            mIdleClock = null;
        }
        if (mCompass != null) {
            mCompass.stop();
            mCompass = null;
        }
        HudSessionManager.getInstance(this).shutdown();
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private Notification createNotification() {
        Intent openAppIntent = new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent openApp = PendingIntent.getActivity(
                this,
                0,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_notification_foreground)
                .setContentTitle(getString(R.string.hud_service_title))
                .setContentText(getString(R.string.hud_service_description))
                .setContentIntent(openApp)
                .setOngoing(true)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build();
    }

    private void createNotificationChannel() {
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID,
                getString(R.string.hud_service_channel),
                NotificationManager.IMPORTANCE_LOW);
        channel.setDescription(getString(R.string.hud_service_description));
        getSystemService(NotificationManager.class).createNotificationChannel(channel);
    }

    /** Same grant check as MainActivity: is this app in the enabled notification listeners? */
    static boolean isNotificationListenerEnabled(Context context) {
        String pkgName = context.getPackageName();
        String flat = Settings.Secure.getString(context.getContentResolver(),
                "enabled_notification_listeners");
        if (!TextUtils.isEmpty(flat)) {
            for (String name : flat.split(":")) {
                ComponentName cn = ComponentName.unflattenFromString(name);
                if (cn != null && TextUtils.equals(pkgName, cn.getPackageName())) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Post a high-priority alert that opens the notification-listener settings
     * when the grant is gone. At most once per process, so a sticky service
     * restart loop cannot spam it. If POST_NOTIFICATIONS was never granted
     * the post is silently dropped and the MainActivity dialog remains the
     * backstop; it never throws.
     */
    static void maybeAlertNotificationAccessLost(Context context) {
        if (isNotificationListenerEnabled(context) || sNlsAlertShown) {
            return;
        }
        sNlsAlertShown = true;
        createNlsAlertChannel(context);
        Intent settingsIntent = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent settings = PendingIntent.getActivity(
                context, 0, settingsIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification alert = new NotificationCompat.Builder(context, NLS_ALERT_CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_notification_foreground)
                .setContentTitle(context.getString(R.string.nls_alert_title))
                .setContentText(context.getString(R.string.nls_alert_text))
                .setContentIntent(settings)
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .build();
        context.getSystemService(NotificationManager.class)
                .notify(NLS_ALERT_NOTIFICATION_ID, alert);
    }

    /** Drop a stale access-lost alert once the listener is bound again. */
    static void clearNotificationAccessAlert(Context context) {
        sNlsAlertShown = false;
        context.getSystemService(NotificationManager.class).cancel(NLS_ALERT_NOTIFICATION_ID);
    }

    private static void createNlsAlertChannel(Context context) {
        NotificationChannel channel = new NotificationChannel(
                NLS_ALERT_CHANNEL_ID,
                context.getString(R.string.nls_alert_channel),
                NotificationManager.IMPORTANCE_HIGH);
        channel.setDescription(context.getString(R.string.nls_alert_channel_description));
        context.getSystemService(NotificationManager.class).createNotificationChannel(channel);
    }
}

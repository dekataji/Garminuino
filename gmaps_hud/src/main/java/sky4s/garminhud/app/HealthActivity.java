package sky4s.garminhud.app;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import sky4s.garminhud.hud.HUDInterface;

/**
 * One live health page. It reads cheap state only. It does not start GPS,
 * screen capture, or navigation. Refresh runs only while the page is visible.
 */
public class HealthActivity extends AppCompatActivity {
    private static final long REFRESH_MS = 1_000L;
    private static final long LISTENER_PROBE_MS = 5_000L;

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final List<Row> mRows = new ArrayList<>();
    private TextView mVerdictTitle;
    private TextView mVerdictReason;
    private boolean mVisible;
    private long mLastListenerProbeAtMs;
    private boolean mListenerHealthy;

    private final Runnable mRefresh = new Runnable() {
        @Override
        public void run() {
            if (!mVisible) {
                return;
            }
            refresh();
            mHandler.postDelayed(this, REFRESH_MS);
        }
    };

    private static final class Row {
        final LinearLayout root;
        final TextView title;
        final TextView state;
        final TextView detail;
        final Button action;
        Runnable actionRun;

        Row(LinearLayout root, TextView title, TextView state,
            TextView detail, Button action) {
            this.root = root;
            this.title = title;
            this.state = state;
            this.detail = detail;
            this.action = action;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(buildContent());
    }

    @Override
    protected void onResume() {
        super.onResume();
        mVisible = true;
        mHandler.removeCallbacks(mRefresh);
        mHandler.post(mRefresh);
    }

    @Override
    protected void onPause() {
        mVisible = false;
        mHandler.removeCallbacks(mRefresh);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        mVisible = false;
        mHandler.removeCallbacks(mRefresh);
        super.onDestroy();
    }

    private View buildContent() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Color.BLACK);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        root.setPadding(pad, pad, pad, pad);
        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        ViewCompat.setOnApplyWindowInsetsListener(scroll, (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            root.setPadding(pad, pad + bars.top, pad, pad + bars.bottom);
            return insets;
        });

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        Button back = new Button(this);
        back.setText("Back");
        back.setMinHeight(dp(48));
        back.setOnClickListener(view -> finish());
        header.addView(back, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setPadding(dp(12), 0, 0, 0);
        TextView title = text(getString(R.string.title_health), 22, Color.WHITE, true);
        TextView subtitle = text(getString(R.string.health_subtitle), 13,
                Color.parseColor("#B0B0B0"), false);
        titles.addView(title);
        titles.addView(subtitle);
        header.addView(titles, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(header);

        LinearLayout verdict = card();
        mVerdictTitle = text("", 24, Color.WHITE, true);
        mVerdictReason = text("", 15, Color.parseColor("#E0E0E0"), false);
        verdict.addView(mVerdictTitle);
        verdict.addView(mVerdictReason);
        root.addView(verdict, cardParams());

        String[] titlesList = {
                "App",
                "Notification access",
                "Listener binding",
                "HUD service",
                "Bluetooth and HUD",
                "Navigation",
                "HUD packets",
                "GPS speed",
                "Screen analysis",
                "Battery optimization",
                "Autostart",
                "Diagnostics"
        };
        for (String rowTitle : titlesList) {
            Row row = buildRow(rowTitle);
            mRows.add(row);
            root.addView(row.root, cardParams());
        }
        return scroll;
    }

    private Row buildRow(String rowTitle) {
        LinearLayout card = card();

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = text(rowTitle, 16, Color.WHITE, true);
        top.addView(title, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView state = text("", 13, Color.WHITE, true);
        state.setGravity(Gravity.END);
        state.setPadding(dp(8), dp(4), dp(8), dp(4));
        top.addView(state, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        card.addView(top);

        TextView detail = text("", 13, Color.parseColor("#B0B0B0"), false);
        detail.setPadding(0, dp(4), 0, 0);
        card.addView(detail);

        Button action = new Button(this);
        action.setMinHeight(dp(48));
        action.setVisibility(View.GONE);
        LinearLayout.LayoutParams actionParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        actionParams.topMargin = dp(8);
        card.addView(action, actionParams);

        Row row = new Row(card, title, state, detail, action);
        action.setOnClickListener(view -> {
            if (row.actionRun != null) {
                row.actionRun.run();
            }
        });
        return row;
    }

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundColor(Color.parseColor("#121212"));
        int pad = dp(12);
        card.setPadding(pad, pad, pad, pad);
        return card;
    }

    private LinearLayout.LayoutParams cardParams() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(12);
        return params;
    }

    private TextView text(String value, int sizeSp, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(sizeSp);
        view.setTextColor(color);
        if (bold) {
            view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        }
        return view;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void refresh() {
        long nowMs = SystemClock.elapsedRealtime();
        HealthState.Snapshot snapshot = HealthState.snapshot();
        SharedPreferences prefs = getSharedPreferences(
                MainActivity.class.getSimpleName(), Context.MODE_PRIVATE);

        boolean grant = HudConnectionService.isNotificationListenerEnabled(this);
        if (nowMs - mLastListenerProbeAtMs >= LISTENER_PROBE_MS
                || mLastListenerProbeAtMs == 0L) {
            mLastListenerProbeAtMs = nowMs;
            mListenerHealthy = grant && NotificationMonitor.isListenerHealthy();
        }
        boolean listenerConnected = NotificationMonitor.isListenerConnected();
        boolean serviceRunning = HudConnectionService.isRunning();

        BluetoothAdapter adapter = null;
        try {
            adapter = BluetoothAdapter.getDefaultAdapter();
        } catch (RuntimeException ignored) {
        }
        boolean bluetoothAvailable = adapter != null;
        boolean bluetoothOn = false;
        try {
            bluetoothOn = adapter != null && adapter.isEnabled();
        } catch (RuntimeException ignored) {
        }
        boolean bluetoothPermission = hasPermission(Manifest.permission.BLUETOOTH_CONNECT);
        HudSessionManager manager = HudSessionManager.getInstance(this);
        HUDInterface.ConnectionCallback.ConnectionState connectionState =
                manager.getConnectionState();
        boolean bluetoothConnected = connectionState
                == HUDInterface.ConnectionCallback.ConnectionState.CONNECTED;
        String savedName = prefs.getString(getString(R.string.bt_bind_name_key), null);
        String savedAddress = prefs.getString(getString(R.string.bt_bind_address_key), null);
        Boolean paired = pairedState(adapter, bluetoothPermission, savedAddress);

        NotificationMonitor monitor = NotificationMonitor.getInstance();
        boolean navigationActive = snapshot.navigationActive
                || (monitor != null && monitor.isNavigating());
        String navigationSource = snapshot.navigationSource != null
                ? snapshot.navigationSource
                : NotificationMonitor.getActiveNavigationPackage();
        long receiptAgeMs = snapshot.lastNavigationReceiptAtMs > 0L
                ? Math.max(0L, nowMs - snapshot.lastNavigationReceiptAtMs) : -1L;
        boolean parseFailedAfterSuccess = snapshot.lastParseFailureAtMs > 0L
                && snapshot.lastParseFailureAtMs > snapshot.lastParseSuccessAtMs;

        boolean fineLocation = hasPermission(Manifest.permission.ACCESS_FINE_LOCATION);
        boolean coarseLocation = hasPermission(Manifest.permission.ACCESS_COARSE_LOCATION);
        boolean backgroundLocation = hasPermission(
                Manifest.permission.ACCESS_BACKGROUND_LOCATION);
        boolean showSpeed = prefs.getBoolean(getString(R.string.option_show_speed), false);
        boolean screenEnabled = prefs.getBoolean(
                getString(R.string.option_traffic_and_lane_detect), false);
        Boolean batteryOptimized = batteryOptimizedState();
        boolean diagnosticsEnabled = NavigationDiagnostics.isEnabled(this);

        HealthState.Inputs inputs = new HealthState.Inputs();
        inputs.notificationAccess = grant;
        inputs.listenerHealthy = mListenerHealthy;
        inputs.hudServiceRunning = serviceRunning;
        inputs.bluetoothAvailable = bluetoothAvailable;
        inputs.bluetoothOn = bluetoothOn;
        inputs.bluetoothPermission = bluetoothPermission;
        inputs.bluetoothConnected = bluetoothConnected;
        inputs.navigationActive = navigationActive;
        inputs.navigationReceiptAgeMs = receiptAgeMs;
        inputs.parseFailedAfterSuccess = parseFailedAfterSuccess;
        inputs.batteryOptimized = batteryOptimized;
        inputs.showSpeedEnabled = showSpeed;
        inputs.locationPermission = fineLocation || coarseLocation;
        inputs.screenAnalysisEnabled = screenEnabled;
        inputs.screenAnalysisRunning = snapshot.screenAnalysisRunning;

        HealthState.Verdict verdict = HealthState.evaluate(inputs);
        mVerdictTitle.setText(verdict.level == HealthState.VerdictLevel.READY
                ? R.string.health_ready
                : verdict.level == HealthState.VerdictLevel.DEGRADED
                ? R.string.health_degraded : R.string.health_not_ready);
        mVerdictTitle.setTextColor(verdict.level == HealthState.VerdictLevel.READY
                ? Color.parseColor("#66BB6A")
                : verdict.level == HealthState.VerdictLevel.DEGRADED
                ? Color.parseColor("#FFCA28") : Color.parseColor("#EF5350"));
        mVerdictReason.setText(verdict.reason);

        int i = 0;
        setRow(i++, HealthState.Level.OK,
                "Version " + BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ")"
                        + "\nPackage " + getPackageName(),
                null, null);

        setRow(i++, grant ? HealthState.Level.OK : HealthState.Level.FAIL,
                grant ? "Grant is ON." : "Grant is OFF. Navigation cannot be read.",
                getString(R.string.health_open_settings),
                this::openNotificationSettings);

        String listenerDetail = (mListenerHealthy
                ? "Live probe passed."
                : grant ? "Grant is ON, but live probe failed."
                : "Live probe cannot pass without the grant.")
                + "\nConnected flag: " + yesNo(listenerConnected)
                + "\nLast connect: " + HealthState.formatAge(snapshot.listenerConnectedAtMs, nowMs)
                + "\nLast disconnect: "
                + HealthState.formatAge(snapshot.listenerDisconnectedAtMs, nowMs)
                + "\nLast rebind: " + HealthState.formatAge(snapshot.lastRebindAtMs, nowMs)
                + (snapshot.lastRebindResult == null
                ? "" : " (" + snapshot.lastRebindResult + ")");
        setRow(i++, mListenerHealthy ? HealthState.Level.OK : HealthState.Level.FAIL,
                listenerDetail,
                grant && !mListenerHealthy
                        ? getString(R.string.health_request_rebind)
                        : getString(R.string.health_open_settings),
                () -> {
                    if (grant && !mListenerHealthy) {
                        HudConnectionService.requestListenerRebind(this, "health screen");
                        mLastListenerProbeAtMs = 0L;
                        Toast.makeText(this, "Rebind requested.", Toast.LENGTH_SHORT).show();
                    } else {
                        openNotificationSettings();
                    }
                });

        setRow(i++, serviceRunning ? HealthState.Level.OK : HealthState.Level.WARN,
                serviceRunning
                        ? "Running. Started "
                        + HealthState.formatAge(snapshot.serviceStartedAtMs, nowMs) + "."
                        : "Not running.",
                serviceRunning ? null : getString(R.string.health_start_service),
                serviceRunning ? null : () -> {
                    if (!hasPermission(Manifest.permission.BLUETOOTH_CONNECT)) {
                        openAppSettings();
                        return;
                    }
                    HudSessionManager.getInstance(this).initialize();
                    boolean started = HudConnectionService.start(this);
                    Toast.makeText(this, started ? "Service start requested."
                            : "Service could not start.", Toast.LENGTH_SHORT).show();
                });

        HealthState.Level bluetoothLevel = !bluetoothAvailable || !bluetoothPermission
                || !bluetoothOn
                ? (navigationActive ? HealthState.Level.FAIL : HealthState.Level.WARN)
                : bluetoothConnected ? HealthState.Level.OK : HealthState.Level.WARN;
        String bluetoothDetail = "Adapter: " + (!bluetoothAvailable ? "not available"
                : bluetoothOn ? "ON" : "OFF")
                + "\nPermission: " + (bluetoothPermission ? "granted" : "not granted")
                + "\nHUD: " + (savedName == null ? "not saved" : savedName)
                + " (" + HealthState.maskBluetoothAddress(savedAddress) + ")"
                + "\nPaired: " + (paired == null ? "unknown" : yesNo(paired))
                + "\nConnection: " + connectionState.name()
                + "\nLast connect: "
                + HealthState.formatAge(snapshot.bluetoothConnectedAtMs, nowMs)
                + "\nLast disconnect: "
                + HealthState.formatAge(snapshot.bluetoothDisconnectedAtMs, nowMs)
                + "\nLast reconnect try: "
                + HealthState.formatAge(snapshot.lastReconnectAtMs, nowMs);
        String bluetoothAction = !bluetoothPermission
                ? getString(R.string.health_open_app_settings)
                : !bluetoothOn ? getString(R.string.health_open_settings)
                : !bluetoothConnected ? getString(R.string.health_open_controls) : null;
        final boolean bluetoothOnFinal = bluetoothOn;
        setRow(i++, bluetoothLevel, bluetoothDetail, bluetoothAction, () -> {
            if (!bluetoothPermission) {
                openAppSettings();
            } else if (!bluetoothOnFinal) {
                openSettings(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
            } else {
                openMainControls(false);
            }
        });

        HealthState.Level navigationLevel = !navigationActive
                ? HealthState.Level.OK
                : receiptAgeMs > 120_000L || parseFailedAfterSuccess
                ? HealthState.Level.FAIL : HealthState.Level.OK;
        if (navigationActive && receiptAgeMs > 60_000L
                && receiptAgeMs <= 120_000L && !parseFailedAfterSuccess) {
            navigationLevel = HealthState.Level.WARN;
        }
        setRow(i++, navigationLevel,
                "Active: " + yesNo(navigationActive)
                        + "\nSource: " + sourceLabel(navigationSource)
                        + "\nLast notification: "
                        + HealthState.formatAge(snapshot.lastNavigationReceiptAtMs, nowMs)
                        + "\nLast parse OK: "
                        + HealthState.formatAge(snapshot.lastParseSuccessAtMs, nowMs)
                        + "\nLast parse fail: "
                        + HealthState.formatAge(snapshot.lastParseFailureAtMs, nowMs)
                        + "\nLast HUD navigation packet: "
                        + HealthState.formatAge(snapshot.lastHudNavigationPacketAtMs, nowMs),
                null, null);

        long drops = snapshot.budgetDrops + snapshot.queueDrops + snapshot.writeFailures
                + snapshot.writeTimeouts;
        setRow(i++, drops == 0L ? HealthState.Level.OK : HealthState.Level.WARN,
                "Sent since service start: " + snapshot.packetsSent
                        + "\nBudget drops: " + snapshot.budgetDrops
                        + "  Queue drops: " + snapshot.queueDrops
                        + "  Coalesced: " + snapshot.coalescedPackets
                        + "\nWrite failures: " + snapshot.writeFailures
                        + "  Timeouts: " + snapshot.writeTimeouts
                        + "\nWriter queue: " + manager.getWriterQueueDepth()
                        + " / " + manager.getWriterQueueCapacity()
                        + "\nLast drop: " + (snapshot.lastDropReason == null
                        ? "none" : snapshot.lastDropReason + ", "
                        + HealthState.formatAge(snapshot.lastDropAtMs, nowMs)),
                null, null);

        HealthState.Level gpsLevel = !showSpeed
                ? HealthState.Level.OK
                : fineLocation || coarseLocation
                ? HealthState.Level.OK : HealthState.Level.WARN;
        setRow(i++, gpsLevel,
                "Show speed: " + yesNo(showSpeed)
                        + "\nPermission: fine " + yesNo(fineLocation)
                        + ", coarse " + yesNo(coarseLocation)
                        + ", background " + yesNo(backgroundLocation)
                        + "\nGPS service: " + (snapshot.gpsServiceRunning ? "running" : "stopped")
                        + "\nLast fix: " + HealthState.formatAge(snapshot.lastGpsFixAtMs, nowMs)
                        + "\nLast speed: " + (snapshot.lastGpsSpeedKmh < 0.0
                        ? "unknown"
                        : String.format(Locale.US, "%.0f km/h", snapshot.lastGpsSpeedKmh)),
                getString(R.string.health_open_app_settings),
                this::openAppSettings);

        HealthState.Level screenLevel = !screenEnabled
                ? HealthState.Level.OK
                : snapshot.screenAnalysisRunning
                ? HealthState.Level.OK : HealthState.Level.WARN;
        setRow(i++, screenLevel,
                "Enabled: " + yesNo(screenEnabled)
                        + "\nCapture: " + (snapshot.screenAnalysisRunning ? "running" : "stopped")
                        + "\nLast frame: "
                        + HealthState.formatAge(snapshot.lastScreenFrameAtMs, nowMs)
                        + "\nLast detection: "
                        + HealthState.formatAge(snapshot.lastDetectionAtMs, nowMs),
                getString(R.string.health_open_controls),
                () -> openMainControls(false));

        setRow(i++, batteryOptimized == null ? HealthState.Level.UNKNOWN
                        : batteryOptimized ? HealthState.Level.WARN : HealthState.Level.OK,
                batteryOptimized == null
                        ? "State is unknown."
                        : batteryOptimized
                        ? "Optimized. Android can stop background work."
                        : "Unrestricted.",
                getString(R.string.health_open_settings),
                () -> openSettings(new Intent(
                        Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)));

        setRow(i++, HealthState.Level.UNKNOWN,
                "Android does not expose this state. Check app settings on HyperOS.",
                getString(R.string.health_open_app_settings),
                this::openAppSettings);

        setRow(i, diagnosticsEnabled ? HealthState.Level.OK : HealthState.Level.UNKNOWN,
                "Recording: " + (diagnosticsEnabled ? "ON" : "OFF")
                        + "\nCurrent session events: " + NavigationDiagnostics.getEventCount()
                        + "\nDropped events: " + NavigationDiagnostics.getDroppedCount()
                        + "\nWriter queue: " + NavigationDiagnostics.getWriterQueueDepth(),
                getString(R.string.health_open_controls),
                () -> openMainControls(true));
    }

    private void setRow(int index, HealthState.Level level, String detail,
                        String actionText, Runnable action) {
        Row row = mRows.get(index);
        row.state.setText(level == HealthState.Level.OK ? R.string.health_ok
                : level == HealthState.Level.WARN ? R.string.health_warn
                : level == HealthState.Level.FAIL ? R.string.health_fail
                : R.string.health_unknown);
        row.state.setTextColor(level == HealthState.Level.OK
                ? Color.parseColor("#66BB6A")
                : level == HealthState.Level.WARN
                ? Color.parseColor("#FFCA28")
                : level == HealthState.Level.FAIL
                ? Color.parseColor("#EF5350")
                : Color.parseColor("#B0B0B0"));
        row.detail.setText(detail);
        row.root.setContentDescription(row.title.getText() + ", "
                + row.state.getText() + ". " + detail);
        if (actionText == null || action == null) {
            row.action.setVisibility(View.GONE);
            row.actionRun = null;
        } else {
            row.action.setText(actionText);
            row.action.setVisibility(View.VISIBLE);
            row.actionRun = action;
        }
    }

    private boolean hasPermission(String permission) {
        return ContextCompat.checkSelfPermission(this, permission)
                == PackageManager.PERMISSION_GRANTED;
    }

    private Boolean pairedState(BluetoothAdapter adapter, boolean permission,
                                String savedAddress) {
        if (adapter == null || !permission || savedAddress == null) {
            return null;
        }
        try {
            Set<BluetoothDevice> bonded = adapter.getBondedDevices();
            if (bonded == null) {
                return null;
            }
            for (BluetoothDevice device : bonded) {
                if (savedAddress.equalsIgnoreCase(device.getAddress())) {
                    return true;
                }
            }
            return false;
        } catch (RuntimeException exception) {
            return null;
        }
    }

    private Boolean batteryOptimizedState() {
        try {
            PowerManager power = getSystemService(PowerManager.class);
            if (power == null) {
                return null;
            }
            return !power.isIgnoringBatteryOptimizations(getPackageName());
        } catch (RuntimeException exception) {
            return null;
        }
    }

    private String sourceLabel(String packageName) {
        if (packageName == null) {
            return "none";
        }
        if (NotificationMonitor.GOOGLE_MAPS_PACKAGE_NAME.equals(packageName)) {
            return "Google Maps";
        }
        if (NotificationMonitor.GOOGLE_MAPS_GO_PACKAGE_NAME.equals(packageName)) {
            return "Maps Go";
        }
        if (NotificationMonitor.AUTOMAPA_PACKAGE_NAME.equals(packageName)) {
            return "AutoMapa";
        }
        return packageName;
    }

    private String yesNo(boolean value) {
        return value ? "yes" : "no";
    }

    private void openNotificationSettings() {
        openSettings(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
    }

    private void openAppSettings() {
        Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
        intent.setData(Uri.parse("package:" + getPackageName()));
        openSettings(intent);
    }

    private void openSettings(Intent intent) {
        try {
            startActivity(intent);
        } catch (RuntimeException exception) {
            try {
                Intent fallback = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                fallback.setData(Uri.parse("package:" + getPackageName()));
                startActivity(fallback);
            } catch (RuntimeException ignored) {
                Toast.makeText(this, "Settings could not open.", Toast.LENGTH_LONG).show();
            }
        }
    }

    private void openMainControls(boolean diagnostics) {
        Intent intent = new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        if (diagnostics) {
            intent.putExtra("open_diagnostics", true);
        }
        try {
            startActivity(intent);
            finish();
        } catch (RuntimeException exception) {
            Toast.makeText(this, "Controls could not open.", Toast.LENGTH_LONG).show();
        }
    }
}

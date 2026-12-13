package sky4s.garminhud.app;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Cheap, thread-safe health facts for the Health screen.
 *
 * <p>All timestamps are elapsed-realtime milliseconds supplied by callers.
 * This class has no Android dependency, so verdict and formatting logic can
 * run in plain unit tests. Hot paths only set volatile fields or increment
 * atomics. No notification text, street name, location, or full Bluetooth
 * address is stored here.</p>
 */
public final class HealthState {
    public enum Level {
        OK,
        WARN,
        FAIL,
        UNKNOWN
    }

    public enum VerdictLevel {
        READY,
        DEGRADED,
        NOT_READY
    }

    public static final class Verdict {
        public final VerdictLevel level;
        public final String reason;

        Verdict(VerdictLevel level, String reason) {
            this.level = level;
            this.reason = reason;
        }
    }

    /** Facts that HealthActivity reads from Android each refresh. */
    public static final class Inputs {
        public boolean notificationAccess;
        public boolean listenerHealthy;
        public boolean hudServiceRunning;
        public boolean bluetoothAvailable = true;
        public boolean bluetoothOn;
        public boolean bluetoothPermission;
        public boolean bluetoothConnected;
        public boolean navigationActive;
        public long navigationReceiptAgeMs = -1L;
        public boolean parseFailedAfterSuccess;
        public Boolean batteryOptimized;
        public boolean showSpeedEnabled;
        public boolean locationPermission;
        public boolean screenAnalysisEnabled;
        public boolean screenAnalysisRunning;
    }

    public static final class Snapshot {
        public long serviceStartedAtMs;
        public long listenerConnectedAtMs;
        public long listenerDisconnectedAtMs;
        public long lastRebindAtMs;
        public String lastRebindResult;
        public String bluetoothState;
        public long bluetoothConnectedAtMs;
        public long bluetoothDisconnectedAtMs;
        public long lastReconnectAtMs;
        public boolean navigationActive;
        public String navigationSource;
        public long lastNavigationReceiptAtMs;
        public long lastParseSuccessAtMs;
        public long lastParseFailureAtMs;
        public long lastHudNavigationPacketAtMs;
        public long packetsSent;
        public long budgetDrops;
        public long queueDrops;
        public long coalescedPackets;
        public long writeFailures;
        public long writeTimeouts;
        public String lastDropReason;
        public long lastDropAtMs;
        public boolean gpsServiceRunning;
        public long lastGpsFixAtMs;
        public double lastGpsSpeedKmh = -1.0;
        public boolean screenAnalysisRunning;
        public long lastScreenFrameAtMs;
        public long lastDetectionAtMs;
    }

    private static volatile long sServiceStartedAtMs;
    private static volatile long sListenerConnectedAtMs;
    private static volatile long sListenerDisconnectedAtMs;
    private static volatile long sLastRebindAtMs;
    private static volatile String sLastRebindResult;
    private static volatile String sBluetoothState = "DISCONNECTED";
    private static volatile long sBluetoothConnectedAtMs;
    private static volatile long sBluetoothDisconnectedAtMs;
    private static volatile long sLastReconnectAtMs;
    private static volatile boolean sNavigationActive;
    private static volatile String sNavigationSource;
    private static volatile long sLastNavigationReceiptAtMs;
    private static volatile long sLastParseSuccessAtMs;
    private static volatile long sLastParseFailureAtMs;
    private static volatile long sLastHudNavigationPacketAtMs;

    private static final AtomicLong sPacketsSent = new AtomicLong();
    private static final AtomicLong sBudgetDrops = new AtomicLong();
    private static final AtomicLong sQueueDrops = new AtomicLong();
    private static final AtomicLong sCoalescedPackets = new AtomicLong();
    private static final AtomicLong sWriteFailures = new AtomicLong();
    private static final AtomicLong sWriteTimeouts = new AtomicLong();
    private static volatile String sLastDropReason;
    private static volatile long sLastDropAtMs;

    private static volatile boolean sGpsServiceRunning;
    private static volatile long sLastGpsFixAtMs;
    private static volatile double sLastGpsSpeedKmh = -1.0;
    private static volatile boolean sScreenAnalysisRunning;
    private static volatile long sLastScreenFrameAtMs;
    private static volatile long sLastDetectionAtMs;

    private HealthState() {
    }

    public static void hudServiceStarted(long elapsedMs) {
        sServiceStartedAtMs = elapsedMs;
        sPacketsSent.set(0L);
        sBudgetDrops.set(0L);
        sQueueDrops.set(0L);
        sCoalescedPackets.set(0L);
        sWriteFailures.set(0L);
        sWriteTimeouts.set(0L);
        sLastDropReason = null;
        sLastDropAtMs = 0L;
    }

    public static void listenerConnected(long elapsedMs) {
        sListenerConnectedAtMs = elapsedMs;
    }

    public static void listenerDisconnected(long elapsedMs) {
        sListenerDisconnectedAtMs = elapsedMs;
    }

    public static void rebindRequested(long elapsedMs, String result) {
        sLastRebindAtMs = elapsedMs;
        sLastRebindResult = result;
    }

    public static void bluetoothState(String state, long elapsedMs) {
        sBluetoothState = state;
        if ("CONNECTED".equals(state)) {
            sBluetoothConnectedAtMs = elapsedMs;
        } else if ("DISCONNECTED".equals(state) || "FAILED".equals(state)) {
            sBluetoothDisconnectedAtMs = elapsedMs;
        }
    }

    public static void reconnectAttempt(long elapsedMs) {
        sLastReconnectAtMs = elapsedMs;
    }

    public static void navigationReceipt(String sourcePackage, long elapsedMs) {
        sNavigationSource = sourcePackage;
        sLastNavigationReceiptAtMs = elapsedMs;
    }

    public static void navigationActive(boolean active, String sourcePackage) {
        sNavigationActive = active;
        if (sourcePackage != null) {
            sNavigationSource = sourcePackage;
        }
        if (!active) {
            sNavigationSource = null;
        }
    }

    public static void parseSuccess(long elapsedMs) {
        sLastParseSuccessAtMs = elapsedMs;
    }

    public static void parseFailure(long elapsedMs) {
        sLastParseFailureAtMs = elapsedMs;
    }

    public static void packetSent(boolean navigationPacket, long elapsedMs) {
        sPacketsSent.incrementAndGet();
        if (navigationPacket) {
            sLastHudNavigationPacketAtMs = elapsedMs;
        }
    }

    public static void budgetDrop(long elapsedMs) {
        sBudgetDrops.incrementAndGet();
        drop("budget", elapsedMs);
    }

    public static void queueDrop(long elapsedMs) {
        sQueueDrops.incrementAndGet();
        drop("queue", elapsedMs);
    }

    public static void packetCoalesced(long elapsedMs) {
        sCoalescedPackets.incrementAndGet();
        drop("coalesced", elapsedMs);
    }

    public static void writeFailure(String reason, long elapsedMs) {
        sWriteFailures.incrementAndGet();
        drop(reason == null ? "write failed" : reason, elapsedMs);
    }

    public static void writeTimeout(long elapsedMs) {
        sWriteTimeouts.incrementAndGet();
        drop("timeout", elapsedMs);
    }

    private static void drop(String reason, long elapsedMs) {
        sLastDropReason = reason;
        sLastDropAtMs = elapsedMs;
    }

    public static void gpsServiceRunning(boolean running) {
        sGpsServiceRunning = running;
    }

    public static void gpsFix(long elapsedMs, double speedKmh) {
        sLastGpsFixAtMs = elapsedMs;
        if (speedKmh >= 0.0) {
            sLastGpsSpeedKmh = speedKmh;
        }
    }

    public static void screenAnalysisRunning(boolean running) {
        sScreenAnalysisRunning = running;
    }

    public static void screenFrame(long elapsedMs) {
        sLastScreenFrameAtMs = elapsedMs;
    }

    public static void detectionSuccess(long elapsedMs) {
        sLastDetectionAtMs = elapsedMs;
    }

    public static Snapshot snapshot() {
        Snapshot snapshot = new Snapshot();
        snapshot.serviceStartedAtMs = sServiceStartedAtMs;
        snapshot.listenerConnectedAtMs = sListenerConnectedAtMs;
        snapshot.listenerDisconnectedAtMs = sListenerDisconnectedAtMs;
        snapshot.lastRebindAtMs = sLastRebindAtMs;
        snapshot.lastRebindResult = sLastRebindResult;
        snapshot.bluetoothState = sBluetoothState;
        snapshot.bluetoothConnectedAtMs = sBluetoothConnectedAtMs;
        snapshot.bluetoothDisconnectedAtMs = sBluetoothDisconnectedAtMs;
        snapshot.lastReconnectAtMs = sLastReconnectAtMs;
        snapshot.navigationActive = sNavigationActive;
        snapshot.navigationSource = sNavigationSource;
        snapshot.lastNavigationReceiptAtMs = sLastNavigationReceiptAtMs;
        snapshot.lastParseSuccessAtMs = sLastParseSuccessAtMs;
        snapshot.lastParseFailureAtMs = sLastParseFailureAtMs;
        snapshot.lastHudNavigationPacketAtMs = sLastHudNavigationPacketAtMs;
        snapshot.packetsSent = sPacketsSent.get();
        snapshot.budgetDrops = sBudgetDrops.get();
        snapshot.queueDrops = sQueueDrops.get();
        snapshot.coalescedPackets = sCoalescedPackets.get();
        snapshot.writeFailures = sWriteFailures.get();
        snapshot.writeTimeouts = sWriteTimeouts.get();
        snapshot.lastDropReason = sLastDropReason;
        snapshot.lastDropAtMs = sLastDropAtMs;
        snapshot.gpsServiceRunning = sGpsServiceRunning;
        snapshot.lastGpsFixAtMs = sLastGpsFixAtMs;
        snapshot.lastGpsSpeedKmh = sLastGpsSpeedKmh;
        snapshot.screenAnalysisRunning = sScreenAnalysisRunning;
        snapshot.lastScreenFrameAtMs = sLastScreenFrameAtMs;
        snapshot.lastDetectionAtMs = sLastDetectionAtMs;
        return snapshot;
    }

    /**
     * Idle is not a failure. A disconnected HUD while idle is a warning.
     * The same fault during active navigation is a blocker.
     */
    public static Verdict evaluate(Inputs inputs) {
        if (!inputs.notificationAccess) {
            return new Verdict(VerdictLevel.NOT_READY, "Notification access is off.");
        }
        if (!inputs.listenerHealthy) {
            return new Verdict(VerdictLevel.NOT_READY,
                    "Access is on, but the listener is not bound.");
        }
        if (inputs.navigationActive && !inputs.hudServiceRunning) {
            return new Verdict(VerdictLevel.NOT_READY, "HUD service is not running.");
        }
        if (inputs.navigationActive && !inputs.bluetoothAvailable) {
            return new Verdict(VerdictLevel.NOT_READY, "Bluetooth is not available.");
        }
        if (inputs.navigationActive && !inputs.bluetoothPermission) {
            return new Verdict(VerdictLevel.NOT_READY, "Bluetooth permission is off.");
        }
        if (inputs.navigationActive && !inputs.bluetoothOn) {
            return new Verdict(VerdictLevel.NOT_READY, "Bluetooth is off.");
        }
        if (inputs.navigationActive && !inputs.bluetoothConnected) {
            return new Verdict(VerdictLevel.NOT_READY, "HUD is not connected.");
        }
        if (inputs.navigationActive && inputs.navigationReceiptAgeMs > 120_000L) {
            return new Verdict(VerdictLevel.NOT_READY, "Navigation data is stale.");
        }

        if (!inputs.hudServiceRunning) {
            return new Verdict(VerdictLevel.DEGRADED, "HUD service is off.");
        }
        if (!inputs.bluetoothAvailable) {
            return new Verdict(VerdictLevel.DEGRADED, "Bluetooth is not available.");
        }
        if (!inputs.bluetoothPermission) {
            return new Verdict(VerdictLevel.DEGRADED, "Bluetooth permission is off.");
        }
        if (!inputs.bluetoothOn) {
            return new Verdict(VerdictLevel.DEGRADED, "Bluetooth is off.");
        }
        if (!inputs.bluetoothConnected) {
            return new Verdict(VerdictLevel.DEGRADED, "HUD is not connected.");
        }
        if (inputs.navigationActive && inputs.parseFailedAfterSuccess) {
            return new Verdict(VerdictLevel.DEGRADED,
                    "Last navigation parse failed.");
        }
        if (inputs.navigationActive && inputs.navigationReceiptAgeMs > 60_000L) {
            return new Verdict(VerdictLevel.DEGRADED,
                    "Navigation data is old.");
        }
        if (Boolean.TRUE.equals(inputs.batteryOptimized)) {
            return new Verdict(VerdictLevel.DEGRADED,
                    "Battery optimization can stop the app.");
        }
        if (inputs.showSpeedEnabled && !inputs.locationPermission) {
            return new Verdict(VerdictLevel.DEGRADED,
                    "Location permission is off. Speed will not show.");
        }
        if (inputs.screenAnalysisEnabled && !inputs.screenAnalysisRunning) {
            return new Verdict(VerdictLevel.DEGRADED,
                    "Screen analysis is on, but capture is stopped.");
        }
        return new Verdict(VerdictLevel.READY, inputs.navigationActive
                ? "Navigation path is live."
                : "Ready. No navigation is active.");
    }

    public static String formatAge(long timestampMs, long nowMs) {
        if (timestampMs <= 0L) {
            return "never";
        }
        long ageMs = Math.max(0L, nowMs - timestampMs);
        if (ageMs < 2_000L) {
            return "now";
        }
        long seconds = ageMs / 1_000L;
        if (seconds < 60L) {
            return seconds + " s ago";
        }
        long minutes = seconds / 60L;
        long restSeconds = seconds % 60L;
        if (minutes < 60L) {
            return restSeconds == 0L
                    ? minutes + " min ago"
                    : minutes + " min " + restSeconds + " s ago";
        }
        long hours = minutes / 60L;
        long restMinutes = minutes % 60L;
        return restMinutes == 0L
                ? hours + " h ago"
                : hours + " h " + restMinutes + " min ago";
    }

    public static String maskBluetoothAddress(String address) {
        if (address == null) {
            return "unknown";
        }
        String[] parts = address.trim().split(":");
        if (parts.length != 6) {
            return "unknown";
        }
        for (String part : parts) {
            if (part.length() != 2) {
                return "unknown";
            }
        }
        return parts[0] + ":**:**:**:**:" + parts[5];
    }
}

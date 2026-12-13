package sky4s.garminhud.app;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class HealthStateTest {
    private HealthState.Inputs readyIdle() {
        HealthState.Inputs inputs = new HealthState.Inputs();
        inputs.notificationAccess = true;
        inputs.listenerHealthy = true;
        inputs.hudServiceRunning = true;
        inputs.bluetoothOn = true;
        inputs.bluetoothPermission = true;
        inputs.bluetoothConnected = true;
        inputs.batteryOptimized = false;
        return inputs;
    }

    @Test
    public void idleWithoutNavigationIsReady() {
        HealthState.Verdict verdict = HealthState.evaluate(readyIdle());
        assertEquals(HealthState.VerdictLevel.READY, verdict.level);
        assertEquals("Ready. No navigation is active.", verdict.reason);
    }

    @Test
    public void notificationAccessOffIsBlocker() {
        HealthState.Inputs inputs = readyIdle();
        inputs.notificationAccess = false;
        inputs.listenerHealthy = false;
        assertEquals(HealthState.VerdictLevel.NOT_READY,
                HealthState.evaluate(inputs).level);
    }

    @Test
    public void grantOnButListenerDeadIsBlocker() {
        HealthState.Inputs inputs = readyIdle();
        inputs.listenerHealthy = false;
        HealthState.Verdict verdict = HealthState.evaluate(inputs);
        assertEquals(HealthState.VerdictLevel.NOT_READY, verdict.level);
        assertEquals("Access is on, but the listener is not bound.", verdict.reason);
    }

    @Test
    public void disconnectedHudIsWarningWhenIdle() {
        HealthState.Inputs inputs = readyIdle();
        inputs.bluetoothConnected = false;
        assertEquals(HealthState.VerdictLevel.DEGRADED,
                HealthState.evaluate(inputs).level);
    }

    @Test
    public void disconnectedHudIsBlockerDuringNavigation() {
        HealthState.Inputs inputs = readyIdle();
        inputs.navigationActive = true;
        inputs.navigationReceiptAgeMs = 1_000L;
        inputs.bluetoothConnected = false;
        assertEquals(HealthState.VerdictLevel.NOT_READY,
                HealthState.evaluate(inputs).level);
    }

    @Test
    public void staleNavigationIsBlocker() {
        HealthState.Inputs inputs = readyIdle();
        inputs.navigationActive = true;
        inputs.navigationReceiptAgeMs = 121_000L;
        assertEquals(HealthState.VerdictLevel.NOT_READY,
                HealthState.evaluate(inputs).level);
    }

    @Test
    public void batteryOptimizationDegradesReadyState() {
        HealthState.Inputs inputs = readyIdle();
        inputs.batteryOptimized = true;
        assertEquals(HealthState.VerdictLevel.DEGRADED,
                HealthState.evaluate(inputs).level);
    }

    @Test
    public void formatsAges() {
        assertEquals("never", HealthState.formatAge(0L, 10_000L));
        assertEquals("now", HealthState.formatAge(9_500L, 10_000L));
        assertEquals("12 s ago", HealthState.formatAge(0L + 1_000L, 13_000L));
        assertEquals("2 min 5 s ago", HealthState.formatAge(1_000L, 126_000L));
        assertEquals("1 h 2 min ago", HealthState.formatAge(1_000L, 3_721_000L));
    }

    @Test
    public void masksBluetoothAddress() {
        assertEquals("AA:**:**:**:**:FF",
                HealthState.maskBluetoothAddress("AA:BB:CC:DD:EE:FF"));
        assertEquals("unknown", HealthState.maskBluetoothAddress("not-an-address"));
        assertEquals("unknown", HealthState.maskBluetoothAddress(null));
    }
}

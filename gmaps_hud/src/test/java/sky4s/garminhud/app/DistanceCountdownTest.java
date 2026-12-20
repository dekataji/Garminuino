package sky4s.garminhud.app;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class DistanceCountdownTest {
    @Test
    public void countsDownFromLastSamples() {
        DistanceCountdown countdown = new DistanceCountdown();
        countdown.record(100f, 0L);
        countdown.record(50f, 5_000L); // 10 m/s

        assertEquals(40f, countdown.estimate(6_000L), 0.01f);
        assertEquals(20f, countdown.estimate(8_000L), 0.01f);
        assertEquals(0f, countdown.estimate(10_000L), 0.01f);
    }

    @Test
    public void noEstimateWithoutRate() {
        DistanceCountdown countdown = new DistanceCountdown();
        countdown.record(50f, 0L);

        assertEquals(-1f, countdown.estimate(1_000L), 0.01f);
    }

    @Test
    public void noEstimateFarFromTurn() {
        DistanceCountdown countdown = new DistanceCountdown();
        countdown.record(300f, 0L);
        countdown.record(250f, 5_000L);

        assertEquals(-1f, countdown.estimate(6_000L), 0.01f);
    }

    @Test
    public void estimateExpires() {
        DistanceCountdown countdown = new DistanceCountdown();
        countdown.record(100f, 0L);
        countdown.record(50f, 5_000L);

        assertEquals(-1f, countdown.estimate(5_000L + 20_001L), 0.01f);
    }

    @Test
    public void distanceJumpUpInvalidatesRate() {
        DistanceCountdown countdown = new DistanceCountdown();
        countdown.record(100f, 0L);
        countdown.record(50f, 5_000L);
        countdown.record(120f, 6_000L); // next leg, distance jumped up

        // Only one sample on the new leg: no rate yet.
        assertEquals(-1f, countdown.estimate(7_000L), 0.01f);
    }

    @Test
    public void resetClearsEstimate() {
        DistanceCountdown countdown = new DistanceCountdown();
        countdown.record(100f, 0L);
        countdown.record(50f, 5_000L);
        countdown.reset();

        assertEquals(-1f, countdown.estimate(6_000L), 0.01f);
    }
}

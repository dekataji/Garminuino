package sky4s.garminhud.app;

/** Blink timing and trigger for a near turn. The HUD has no animation command. */
final class TurnBlink {
    static final float THRESHOLD_METRES = 100f;
    static final long ON_MS = 700L;
    static final long OFF_MS = 300L;
    // Traffic stops can make notifications sparse, so the limit is generous.
    // It still stops a blink that runs on a dead or frozen navigation feed.
    static final long FRESH_MS = 60_000L;
    static final long RETRY_OFF_MS = 200L;
    static final long RETRY_ON_MS = 150L;

    static boolean isFresh(long lastUpdateMs, long nowMs) {
        return lastUpdateMs > 0L && nowMs - lastUpdateMs <= FRESH_MS;
    }

    private TurnBlink() {
    }

    static boolean shouldBlink(String distanceNum, String distanceUnit,
            boolean hasManeuver, boolean rerouting) {
        if (!hasManeuver || rerouting || distanceNum == null || distanceUnit == null) {
            return false;
        }
        float distance;
        try {
            distance = Float.parseFloat(distanceNum);
        } catch (NumberFormatException exception) {
            return false;
        }
        float metres;
        switch (distanceUnit) {
            case "m":
                metres = distance;
                break;
            case "km":
                metres = distance * 1000f;
                break;
            case "ft":
                metres = distance * 0.3048f;
                break;
            case "mi":
                metres = distance * 1609.344f;
                break;
            default:
                return false;
        }
        // 0.1 km parses to slightly over 100 m in float.
        return metres >= 0f && metres <= THRESHOLD_METRES + 0.5f;
    }
}

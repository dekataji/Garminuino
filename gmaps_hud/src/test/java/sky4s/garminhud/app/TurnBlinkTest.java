package sky4s.garminhud.app;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TurnBlinkTest {
    @Test
    public void blinksAtOrBelow100Metres() {
        assertTrue(TurnBlink.shouldBlink("100", "m", true, false));
        assertTrue(TurnBlink.shouldBlink("0", "m", true, false));
        assertFalse(TurnBlink.shouldBlink("101", "m", true, false));
    }

    @Test
    public void convertsOtherUnits() {
        assertTrue(TurnBlink.shouldBlink("0.1", "km", true, false));
        assertFalse(TurnBlink.shouldBlink("0.2", "km", true, false));
        assertTrue(TurnBlink.shouldBlink("328", "ft", true, false));
        assertFalse(TurnBlink.shouldBlink("400", "ft", true, false));
        assertFalse(TurnBlink.shouldBlink("0.1", "mi", true, false));
    }

    @Test
    public void rejectsUnknownOrMissingDistance() {
        assertFalse(TurnBlink.shouldBlink("-1", "m", true, false));
        assertFalse(TurnBlink.shouldBlink(null, "m", true, false));
        assertFalse(TurnBlink.shouldBlink("50", null, true, false));
        assertFalse(TurnBlink.shouldBlink("50", "yd", true, false));
        assertFalse(TurnBlink.shouldBlink("near", "m", true, false));
    }

    @Test
    public void requiresManeuverAndNoRerouting() {
        assertFalse(TurnBlink.shouldBlink("50", "m", false, false));
        assertFalse(TurnBlink.shouldBlink("50", "m", true, true));
    }
}

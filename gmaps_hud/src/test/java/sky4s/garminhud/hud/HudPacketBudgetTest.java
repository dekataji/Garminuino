package sky4s.garminhud.hud;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class HudPacketBudgetTest {
    @Test
    public void lowTrafficStopsAtTwo() {
        HudPacketBudget budget = new HudPacketBudget(1_000L);
        record(budget, 2, 1_100L);

        assertFalse(budget.canSend(HudPacketBudget.Priority.LOW, 1_100L));
        assertTrue(budget.canSend(HudPacketBudget.Priority.NORMAL, 1_100L));
    }

    @Test
    public void arrowAndDistanceFitAfterLowNormalAndBlinkOff() {
        HudPacketBudget budget = new HudPacketBudget(1_000L);
        // Worst near-turn second: GPS uses the low slots, time or lanes use
        // the normal slot, then the blink OFF frame takes the fourth slot.
        record(budget, 2, 1_100L);
        assertTrue(budget.canSend(HudPacketBudget.Priority.NORMAL, 1_100L));
        budget.recordSuccess(1_100L);
        assertFalse(budget.canSend(HudPacketBudget.Priority.NORMAL, 1_100L));
        assertTrue(budget.canSend(HudPacketBudget.Priority.BLINK_OFF, 1_100L));
        budget.recordSuccess(1_100L);
        assertFalse(budget.canSend(HudPacketBudget.Priority.BLINK_OFF, 1_100L));

        // Arrow ON and distance must still fit.
        assertTrue(budget.canSend(HudPacketBudget.Priority.NAVIGATION, 1_100L));
        budget.recordSuccess(1_100L);
        assertTrue(budget.canSend(HudPacketBudget.Priority.NAVIGATION, 1_100L));
        budget.recordSuccess(1_100L);
        assertFalse(budget.canSend(HudPacketBudget.Priority.NAVIGATION, 1_100L));
    }

    @Test
    public void checksAndFailedWritesDoNotConsumeSlots() {
        HudPacketBudget budget = new HudPacketBudget(1_000L);

        // canSend without recordSuccess is a failed or disconnected write.
        for (int i = 0; i < 20; i++) {
            assertTrue(budget.canSend(HudPacketBudget.Priority.LOW, 1_100L));
        }
    }

    @Test
    public void expiredWindowResetsBudget() {
        HudPacketBudget budget = new HudPacketBudget(1_000L);
        record(budget, 6, 1_100L);

        assertFalse(budget.isUpdatable(1_100L));
        assertTrue(budget.isUpdatable(2_001L));
        assertTrue(budget.canSend(HudPacketBudget.Priority.LOW, 2_001L));
    }

    private static void record(HudPacketBudget budget, int count, long nowMs) {
        for (int i = 0; i < count; i++) {
            budget.recordSuccess(nowMs);
        }
    }
}

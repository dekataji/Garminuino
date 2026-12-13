package sky4s.garminhud.hud;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class HudWriterQueueTest {
    @Test
    public void navigationJumpsAheadOfLowTraffic() throws Exception {
        HudWriterQueue<String> queue = new HudWriterQueue<>(8);
        queue.offer("speed", 0, "speed");
        queue.offer("time", 1, "time");
        queue.offer("arrow", 3, "direction");
        assertEquals("arrow", queue.take().value);
        assertEquals("time", queue.take().value);
        assertEquals("speed", queue.take().value);
    }

    @Test
    public void sameKeyCoalescesToLatest() throws Exception {
        HudWriterQueue<String> queue = new HudWriterQueue<>(8);
        queue.offer("speed-40", 0, "speed");
        assertEquals(HudWriterQueue.OfferResult.REPLACED,
                queue.offer("speed-41", 0, "speed").result);
        assertEquals(1, queue.size());
        assertEquals("speed-41", queue.take().value);
    }

    @Test
    public void blinkOffCannotReplacePendingArrowOn() throws Exception {
        HudWriterQueue<String> queue = new HudWriterQueue<>(8);
        queue.offer("arrow-on", 3, "direction");
        assertEquals(HudWriterQueue.OfferResult.DROPPED_LOWER_PRIORITY,
                queue.offer("blink-off", 2, "direction").result);
        assertEquals("arrow-on", queue.take().value);
    }

    @Test
    public void fullQueueDropsLowAndEvictsForNavigation() throws Exception {
        HudWriterQueue<String> queue = new HudWriterQueue<>(2);
        queue.offer("speed", 0, "speed");
        queue.offer("camera", 0, "camera");
        assertEquals(HudWriterQueue.OfferResult.DROPPED_FULL,
                queue.offer("brightness", 0, "brightness").result);
        assertEquals(HudWriterQueue.OfferResult.REPLACED,
                queue.offer("distance", 3, "distance").result);
        assertEquals("distance", queue.take().value);
    }
}

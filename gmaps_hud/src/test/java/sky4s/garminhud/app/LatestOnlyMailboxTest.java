package sky4s.garminhud.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class LatestOnlyMailboxTest {
    @Test
    public void burstKeepsOnlyLatestPerSource() throws Exception {
        LatestOnlyMailbox<String, Integer> mailbox = new LatestOnlyMailbox<>();
        assertFalse(mailbox.offer("maps", 1));
        assertTrue(mailbox.offer("maps", 2));
        assertTrue(mailbox.offer("maps", 3));
        assertEquals(1, mailbox.size());
        assertEquals(Integer.valueOf(3), mailbox.take());
    }

    @Test
    public void distinctSourcesAreKept() throws Exception {
        LatestOnlyMailbox<String, Integer> mailbox = new LatestOnlyMailbox<>();
        mailbox.offer("maps", 1);
        mailbox.offer("automapa", 2);
        assertEquals(2, mailbox.size());
        assertEquals(Integer.valueOf(1), mailbox.take());
        assertEquals(Integer.valueOf(2), mailbox.take());
    }

    @Test
    public void closeClearsPendingWork() throws Exception {
        LatestOnlyMailbox<String, Integer> mailbox = new LatestOnlyMailbox<>();
        mailbox.offer("maps", 1);
        mailbox.close();
        assertNull(mailbox.take());
        assertFalse(mailbox.offer("maps", 2));
    }
}

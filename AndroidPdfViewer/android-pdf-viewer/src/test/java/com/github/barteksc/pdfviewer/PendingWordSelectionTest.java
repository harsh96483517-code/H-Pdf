// Written by Mudlej. License is GPLv3.
package com.github.barteksc.pdfviewer;

import org.junit.Test;
import static org.junit.Assert.*;

public class PendingWordSelectionTest {
    private final PendingWordSelection pending = new PendingWordSelection();

    @Test
    public void aStartedRequestIsCurrentAndWaitsForItsPage() {
        int request = pending.begin(4);
        assertTrue(pending.isPending());
        assertTrue(pending.isCurrent(request));
        assertEquals(4, pending.page());
    }

    @Test
    public void cancellingMakesTheRequestStaleAndFreesItsPage() {
        int request = pending.begin(4);
        pending.cancel();
        assertFalse(pending.isPending());
        assertFalse(pending.isCurrent(request));
        assertEquals(-1, pending.page());
    }

    @Test
    public void aNewerRequestReplacesTheOlderOne() {
        int older = pending.begin(4);
        int newer = pending.begin(4);
        assertFalse(pending.isCurrent(older));
        assertTrue(pending.isCurrent(newer));
        pending.finish(older);
        assertEquals(4, pending.page());
        pending.finish(newer);
        assertEquals(-1, pending.page());
        assertFalse(pending.isCurrent(newer));
    }

    @Test
    public void nothingIsPendingBeforeTheFirstRequest() {
        assertFalse(pending.isPending());
        assertFalse(pending.isCurrent(0));
        assertEquals(-1, pending.page());
    }
}

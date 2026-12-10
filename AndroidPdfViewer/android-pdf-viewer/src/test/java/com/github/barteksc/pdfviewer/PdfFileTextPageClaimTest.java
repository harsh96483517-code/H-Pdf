// Written by Mudlej. License is GPLv3.
package com.github.barteksc.pdfviewer;

import android.os.Looper;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.mockito.MockedStatic;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class PdfFileTextPageClaimTest extends PdfFileTestSupport.PageLifetimeTest {
    private void whileMaintenanceWaits(Runnable onMainThread) throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        PdfFile.maintenance.execute(() -> {
            try {
                release.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        Looper mainLooper = mock(Looper.class);
        when(mainLooper.isCurrentThread()).thenReturn(true);
        try (MockedStatic<Looper> looper = mockStatic(Looper.class)) {
            looper.when(Looper::getMainLooper).thenReturn(mainLooper);
            onMainThread.run();
        } finally {
            release.countDown();
        }
        PdfFile.maintenance.submit(() -> { }).get(10, TimeUnit.SECONDS);
    }

    @Test
    public void aQueuedCloseRunsWhenNobodyClaimsThePage() throws Exception {
        fixture.file.ensureTextPage(2);
        whileMaintenanceWaits(() -> fixture.file.closeTextPageLater(2));
        verify(fixture.core).closeTextPage(fixture.document, 2);
    }

    @Test
    public void claimingAnOpenTextPageCancelsItsQueuedClose() throws Exception {
        fixture.file.ensureTextPage(2);
        whileMaintenanceWaits(() -> {
            fixture.file.closeTextPageLater(2);
            assertTrue(fixture.file.claimTextPage(2));
        });
        verify(fixture.core, never()).closeTextPage(fixture.document, 2);
        assertTrue(fixture.file.isTextPageReady(2));
    }

    @Test
    public void aPageWithoutTextCannotBeClaimed() {
        assertFalse(fixture.file.claimTextPage(2));
        fixture.file.ensureTextPage(2);
        fixture.file.closeTextPage(2);
        assertFalse(fixture.file.claimTextPage(2));
    }
}

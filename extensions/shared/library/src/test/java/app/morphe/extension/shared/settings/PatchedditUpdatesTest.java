/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.extension.shared.settings;

import org.junit.Test;

import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class PatchedditUpdatesTest {
    @Test
    public void aFreshInstallOrRepatchChecksWithoutWaitingForThePreviousBuild() {
        assertTrue(PatchedditUpdates.checkDue(1000L, 0L, "2.5.0", null));
        assertTrue(PatchedditUpdates.checkDue(1001L, 1000L, "2.5.1", "2.5.0"));
    }

    @Test
    public void attemptsAreThrottledForOneDayUnlessTheClockMovesBack() {
        long checked = 1000L;
        long day = TimeUnit.DAYS.toMillis(1);
        assertFalse(PatchedditUpdates.checkDue(checked + day - 1, checked, "2.5.0", "2.5.0"));
        assertTrue(PatchedditUpdates.checkDue(checked + day, checked, "2.5.0", "2.5.0"));
        assertTrue(PatchedditUpdates.checkDue(checked - 1, checked, "2.5.0", "2.5.0"));
    }

    @Test
    public void offersIgnoreEquivalentVersionsAndStaleReleaseMetadata() {
        assertTrue(PatchedditUpdates.isNewOffer("2.5.0-dev.9", null));
        assertFalse(PatchedditUpdates.isNewOffer("v2.5.0-dev.10+build", "2.5.0-dev.10"));
        assertFalse(PatchedditUpdates.isNewOffer("2.5.0-dev.9", "2.5.0-dev.10"));
        assertTrue(PatchedditUpdates.isNewOffer("2.5.0", "2.5.0-dev.10"));
    }
}

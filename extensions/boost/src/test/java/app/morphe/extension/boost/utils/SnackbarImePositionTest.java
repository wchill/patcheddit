/*
 * Copyright 2026 wchill. See NOTICE for GPLv3 section 7 terms.
 */
package app.morphe.extension.boost.utils;

import org.junit.Test;
import static org.junit.Assert.*;

public class SnackbarImePositionTest {
    @Test public void clampsOccludedNavigationAnchorWithoutCumulativeMovement() {
        SnackbarImePosition position = new SnackbarImePosition();
        assertEquals(-299f, position.update(0, 2119, 1820, true), 0);
        assertEquals(-299f, position.update(-299, 1820, 1820, true), 0);
        assertEquals(0f, position.update(-299, 1820, 2424, false), 0);
    }

    @Test public void doesNotAddKeyboardHeightToAlreadyResizedOrHigherAnchoredContent() {
        SnackbarImePosition position = new SnackbarImePosition();
        assertEquals(0f, position.update(0, 1796, 1820, true), 0);
        assertEquals(0f, position.update(0, 1500, 1820, true), 0);
        assertEquals(-120f, position.update(0, 1200, 1080, true), 0);
    }

    @Test public void leavesNativeAnimationAloneAfterItTakesBackTranslation() {
        SnackbarImePosition position = new SnackbarImePosition();
        position.update(0, 2119, 1820, true);
        assertEquals(80f, position.update(80, 2199, 2424, false), 0);
        assertEquals(40f, position.update(40, 2159, 2424, false), 0);
    }
}

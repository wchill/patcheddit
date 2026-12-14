/*
 * Copyright 2026 wchill. See NOTICE for GPLv3 section 7 terms.
 */
package app.morphe.extension.boost.utils;

import org.junit.Test;
import static org.junit.Assert.*;

public class FilteredPageBudgetTest {
    @Test public void stopsAfterFiveContinuationsAndManualActionRearmsWithoutLosingCursorHistory() {
        FilteredPageBudget budget = new FilteredPageBudget();
        Object paginator = new Object();
        for (int i = 0; i < 5; i++) {
            budget.page(paginator, i == 0 ? null : "p" + i, "p" + (i + 1), true, true);
            assertTrue(budget.automatic(100 + i));
            assertFalse(budget.viewportFill());
        }
        budget.page(paginator, "p5", "p6", true, true);
        assertFalse(budget.automatic(110));
        assertFalse(budget.automatic(111));
        assertEquals(5, budget.streak[0]);
        budget.manual();
        budget.page(paginator, "p6", "p7", true, true);
        assertTrue(budget.automatic(120));
    }

    @Test public void suppressesViewportBypassEvenWhenAutomaticHelperWasNeverCalled() {
        FilteredPageBudget budget = new FilteredPageBudget();
        Object paginator = new Object();
        budget.page(paginator, null, "a", true, true);
        assertFalse(budget.viewportFill());
        assertEquals(0, budget.streak[0]);
        budget.page(paginator, "a", "b", true, false);
        assertTrue(budget.viewportFill());
        assertEquals(0, budget.streak[0]);
    }

    @Test public void stopsRepeatedAndCyclicCursorsButAllowsRefreshAndOtherPaginators() {
        FilteredPageBudget budget = new FilteredPageBudget();
        Object paginator = new Object();
        budget.page(paginator, null, "a", true, true);
        budget.page(paginator, "a", "b", true, true);
        budget.page(paginator, "b", "a", true, true);
        assertFalse(budget.automatic(100));
        budget.manual();
        budget.page(paginator, "a", "a", true, true);
        assertFalse(budget.automatic(101));
        budget.page(paginator, null, "a", true, true);
        assertTrue(budget.automatic(102));
        budget.page(new Object(), "a", "b", true, true);
        assertTrue(budget.automatic(103));
    }

    @Test public void exhaustedCursorNeverAutoAdvancesOrFillsViewport() {
        FilteredPageBudget budget = new FilteredPageBudget();
        budget.page(new Object(), null, null, false, true);
        assertFalse(budget.automatic(100));
        assertFalse(budget.viewportFill());
        budget.manual();
        assertFalse(budget.automatic(101));
    }

    @Test public void slowResponsesDoNotResetAKnownPaginatorsQuota() {
        FilteredPageBudget budget = new FilteredPageBudget();
        Object paginator = new Object();
        for (int i = 0; i < 5; i++) {
            budget.page(paginator, i == 0 ? null : "p" + i, "p" + (i + 1), true, true);
            assertTrue(budget.automatic(30_000L * (i + 1)));
        }
        budget.page(paginator, "p5", "p6", true, true);
        assertFalse(budget.automatic(300_000));
    }
}

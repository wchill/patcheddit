/*
 * Copyright 2026 wchill. See NOTICE for GPLv3 section 7 terms.
 */
package app.morphe.extension.boost.utils;

import java.lang.ref.WeakReference;
import java.util.LinkedHashSet;
import java.util.Set;

final class FilteredPageBudget {
    final long[] streak = new long[2];
    private final Set<String> cursors = new LinkedHashSet<>();
    private WeakReference<Object> paginator = new WeakReference<>(null);
    private boolean known, more, repeated, empty;

    boolean page(Object owner, String before, String after, boolean more, boolean empty) {
        boolean reset = owner != null && (paginator.get() != owner || before == null);
        if (reset) {
            manual();
            cursors.clear();
        }
        known = owner != null;
        if (known) paginator = new WeakReference<>(owner);
        this.more = more;
        this.empty = empty;
        repeated = known && after != null && (after.equals(before) || cursors.contains(after));
        if (!empty) {
            manual();
            cursors.clear();
        }
        if (known && after != null) {
            cursors.add(after);
            if (cursors.size() > 64) cursors.remove(cursors.iterator().next());
        }
        return reset || !empty;
    }

    boolean automatic(long now) {
        if (known && (!more || repeated)) return false;
        // A known native cursor chain must not silently re-arm after a slow response.
        if (!known && now - streak[1] > BoostFilteredPageAutoLoad.STREAK_WINDOW_MS) streak[0] = 0;
        if (streak[0] >= BoostFilteredPageAutoLoad.MAX_CONSECUTIVE_AUTO_LOADS) return false;
        streak[0]++;
        streak[1] = now;
        return true;
    }

    boolean viewportFill() { return !empty && !repeated && (!known || more); }

    void manual() { streak[0] = 0; streak[1] = 0; }
}

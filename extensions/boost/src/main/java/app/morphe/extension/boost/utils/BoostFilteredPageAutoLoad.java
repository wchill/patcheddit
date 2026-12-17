/*
 * Modifications Copyright 2026 brealorg.
 *
 * See the included NOTICE file for GPLv3 §7(b) and §7(c) terms that apply to this code.
 * Adapted from https://github.com/brealorg/breal-morphe-patches (82d70f7).
 */

package app.morphe.extension.boost.utils;

import android.os.SystemClock;
import android.util.Log;
import android.view.View;

import java.util.Map;
import java.util.WeakHashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.lang.ref.WeakReference;
import net.dean.jraw.paginators.Paginator;
import net.dean.jraw.models.Listing;
import com.rubenmayayo.reddit.ui.fragments.SubmissionRecyclerViewFragment;
import com.rubenmayayo.reddit.ui.fragments.SubmissionRemoveClickListener;

/**
 * Loads the next page when content-type filters remove every post on a page.
 *
 * Boost otherwise shows an indefinite "Results were filtered / Load next"
 * Snackbar. Its action is the only way to continue: no items were added, so
 * scrolling cannot trigger pagination, and swiping the Snackbar away leaves
 * the feed stuck (issue #179). After a bounded number of consecutive filtered
 * pages the native Snackbar is shown again, so heavily filtered feeds do not
 * page through the API indefinitely.
 */
@SuppressWarnings("unused")
public final class BoostFilteredPageAutoLoad {
    private static final String TAG = "MorpheFilteredAutoLoad";
    private static final String MARKER =
            "MORPHE_BOOST_FILTERED_PAGE_AUTOLOAD_ISSUE179_V1";

    /** Consecutive fully filtered pages loaded without user action. */
    static final int MAX_CONSECUTIVE_AUTO_LOADS = 5;

    /** A filtered page arriving later than this starts a new streak. */
    static final long STREAK_WINDOW_MS = 20_000L;

    private static final Map<View, long[]> STREAKS = new WeakHashMap<>();
    private static final Map<View, FilteredPageBudget> BUDGETS = new WeakHashMap<>();
    private static final Map<List<?>, Cursor> LOADED = new IdentityHashMap<>();
    private static final ThreadLocal<Cursor> LOADING = new ThreadLocal<>();

    private static final class Cursor {
        final WeakReference<Paginator> paginator;
        final String before;
        String after;
        boolean more;

        Cursor(Paginator paginator) {
            this.paginator = new WeakReference<>(paginator);
            before = after(paginator);
        }
    }

    private BoostFilteredPageAutoLoad() {
    }

    /**
     * Called instead of showing the "Load next" Snackbar.
     *
     * @return true when the next page was scheduled and the Snackbar must be skipped.
     */
    public static boolean onPageFiltered(
            View view,
            View.OnClickListener loadNext
    ) {
        if (view == null || loadNext == null) {
            return false;
        }

        FilteredPageBudget budget = budget(view);
        long[] streak = budget.streak;
        if (!budget.automatic(SystemClock.elapsedRealtime())) {
            Log.i(
                    TAG,
                    "limit reached, showing native Snackbar marker="
                            + MARKER
                            + " pages="
                            + streak[0]
            );
            return false;
        }
        STREAKS.put(view, streak);

        Log.i(
                TAG,
                "loading next page marker="
                        + MARKER
                        + " page="
                        + streak[0]
        );

        // Leave the presenter callback that delivered the filtered page first.
        view.post(() -> loadNext.onClick(view));
        return true;
    }

    public static void beginLoad(Paginator paginator) {
        LOADING.set(new Cursor(paginator));
    }

    public static void finishLoad(Paginator paginator, List<?> raw) {
        Cursor cursor = LOADING.get();
        LOADING.remove();
        if (cursor == null || raw == null || cursor.paginator.get() != paginator) return;
        cursor.after = after(paginator);
        cursor.more = paginator != null && paginator.hasNext();
        synchronized (LOADED) {
            // Cancelled native callbacks may never consume their exact raw-list snapshot.
            if (LOADED.size() >= 64) LOADED.clear();
            LOADED.put(raw, cursor);
        }
    }

    private static String after(Paginator paginator) {
        Listing<?> listing = paginator == null ? null : paginator.getCurrentListing();
        return listing == null ? null : listing.getAfter();
    }

    private static View recycler(Object fragment) {
        return fragment instanceof SubmissionRecyclerViewFragment
                ? ((SubmissionRecyclerViewFragment) fragment).mRecyclerView : null;
    }

    private static FilteredPageBudget budget(View view) {
        FilteredPageBudget result = BUDGETS.get(view);
        if (result == null) BUDGETS.put(view, result = new FilteredPageBudget());
        return result;
    }

    public static void onNativePage(Object fragment, List<?> raw, List<?> filtered) {
        View view = recycler(fragment);
        if (view == null || filtered == null) return;
        Cursor cursor;
        synchronized (LOADED) { cursor = LOADED.remove(raw); }
        if (budget(view).page(cursor == null ? null : cursor.paginator.get(),
                cursor == null ? null : cursor.before, cursor == null ? null : cursor.after,
                cursor != null && cursor.more, filtered.isEmpty())) STREAKS.remove(view);
    }

    public static boolean postViewportFill(View view, Runnable fill) {
        FilteredPageBudget budget = BUDGETS.get(view);
        return (budget == null || budget.viewportFill()) && view.post(fill);
    }

    public static View.OnClickListener manualAction(View.OnClickListener action) {
        if (!(action instanceof SubmissionRemoveClickListener)) return action;
        Object fragment = ((SubmissionRemoveClickListener) action).fragment;
        return clicked -> {
            View view = recycler(fragment);
            if (view != null) {
                budget(view).manual();
                STREAKS.remove(view);
            }
            action.onClick(clicked);
        };
    }
}

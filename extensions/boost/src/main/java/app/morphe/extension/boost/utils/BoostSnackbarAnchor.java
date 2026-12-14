/*
 * Modifications Copyright 2026 brealorg.
 *
 * See the included NOTICE file for GPLv3 §7(b) and §7(c) terms that apply to this code.
 * Adapted from https://github.com/brealorg/breal-morphe-patches (82d70f7).
 */

package app.morphe.extension.boost.utils;

import android.content.res.Resources;
import android.graphics.Rect;
import android.os.Build;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.view.WindowInsets;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

import app.morphe.extension.shared.settings.PatchSettings;

/**
 * Anchors Boost Snackbars above the visible bottom navigation.
 *
 * Most Boost Snackbars are shown without an anchor (or anchored to the hidden
 * legacy navigation), so they are laid out in the navigation's slot and cover
 * it. Material's own anchor API keeps them above the navigation.
 */
@SuppressWarnings("unused")
public final class BoostSnackbarAnchor {
    private static final String TAG = "MorpheSnackbarAnchor";
    private static final String MARKER =
            "MORPHE_BOOST_SNACKBAR_NAV_ANCHOR_V1";
    private static final String NAVIGATION_ID_NAME = "bottom_navigation_view";
    private static final String BOOST_PACKAGE = "com.rubenmayayo.reddit";
    private static final Set<View> IME_TRACKED = Collections.newSetFromMap(new WeakHashMap<>());

    private BoostSnackbarAnchor() {
    }

    /**
     * Called at the start of BaseTransientBottomBar.show().
     *
     * @return the navigation to anchor to, or null to keep the native anchor.
     */
    public static View anchorFor(
            ViewGroup targetParent,
            View currentAnchor,
            View snackbarView
    ) {
        if (targetParent == null) {
            return null;
        }
        if (snackbarView != null && IME_TRACKED.add(snackbarView)) {
            ImeTracker tracker = new ImeTracker(snackbarView);
            snackbarView.addOnAttachStateChangeListener(tracker);
            if (snackbarView.isAttachedToWindow()) tracker.onViewAttachedToWindow(snackbarView);
        }

        View navigation = findNavigation(targetParent);

        if (navigation == null || !isOnScreen(navigation)) {
            return null;
        }

        ViewParent coordinator = navigation.getParent();

        if (coordinator != targetParent && coordinator instanceof ViewGroup) {
            // Not a dependency of the FABs next to the navigation.
            BoostFabClearance.trackForeignObstruction(
                    (ViewGroup) coordinator,
                    snackbarView
            );
        }

        if (currentAnchor != null && currentAnchor.isShown()) {
            return null;
        }

        Log.i(
                TAG,
                "anchored to navigation marker="
                        + MARKER
                        + " replacedHiddenAnchor="
                        + (currentAnchor != null)
        );
        return navigation;
    }

    private static final class ImeTracker implements View.OnAttachStateChangeListener,
            ViewTreeObserver.OnPreDrawListener {
        final View snackbar;
        final SnackbarImePosition position = new SnackbarImePosition();
        final Rect frame = new Rect();
        final int[] location = new int[2];
        ViewTreeObserver observer;

        ImeTracker(View snackbar) { this.snackbar = snackbar; }

        @Override public void onViewAttachedToWindow(View view) {
            observer = snackbar.getViewTreeObserver();
            observer.addOnPreDrawListener(this);
        }

        @Override public void onViewDetachedFromWindow(View view) {
            if (observer != null && observer.isAlive()) observer.removeOnPreDrawListener(this);
            observer = null;
            float current = snackbar.getTranslationY();
            snackbar.setTranslationY(position.update(current, 0, 0, false));
        }

        @Override public boolean onPreDraw() {
            try {
                View root = snackbar.getRootView();
                root.getWindowVisibleDisplayFrame(frame);
                if (frame.isEmpty()) return true;
                boolean ime;
                if (Build.VERSION.SDK_INT >= 30) {
                    WindowInsets insets = root.getRootWindowInsets();
                    ime = insets != null && insets.isVisible(WindowInsets.Type.ime());
                } else {
                    root.getLocationOnScreen(location);
                    int covered = location[1] + root.getHeight() - frame.bottom;
                    ime = covered > Math.max(80 * root.getResources().getDisplayMetrics().density,
                            root.getHeight() / 5f);
                }
                ime &= PatchSettings.isEnabled("morphe_patch_anchor_boost_snackbars_above_bottom_navigation", true);
                snackbar.getLocationOnScreen(location);
                float current = snackbar.getTranslationY();
                // Keep Material's anchor/margins intact; only clamp its settled position above the IME.
                float target = position.update(current, location[1] + snackbar.getHeight(), frame.bottom, ime);
                if (Math.abs(current - target) >= 0.5f) snackbar.setTranslationY(target);
            } catch (RuntimeException error) {
                Log.w(TAG, "Unable to keep Snackbar above the IME", error);
            }
            return true;
        }
    }

    private static View findNavigation(ViewGroup targetParent) {
        int id = navigationId(targetParent);

        if (id == 0) {
            return null;
        }

        View navigation = targetParent.findViewById(id);

        if (navigation == null) {
            // Snackbars hosted below the coordinator (e.g. a content frame).
            navigation = targetParent.getRootView().findViewById(id);
        }

        return navigation;
    }

    private static boolean isOnScreen(View navigation) {
        // Hidden by scroll (HideBottomViewOnScrollBehavior translates it out).
        return navigation.isShown()
                && navigation.getHeight() > 0
                && navigation.getTranslationY() < navigation.getHeight() / 2f;
    }

    private static int navigationId(View view) {
        Resources resources = view.getResources();
        int id = resources.getIdentifier(
                NAVIGATION_ID_NAME,
                "id",
                view.getContext().getPackageName()
        );

        return id != 0
                ? id
                : resources.getIdentifier(NAVIGATION_ID_NAME, "id", BOOST_PACKAGE);
    }
}

/*
 * Copyright 2026 wchill. See NOTICE for GPLv3 section 7 terms.
 */
package app.morphe.extension.boost.utils;

final class SnackbarImePosition {
    private boolean applied;
    private float lastTranslation;

    float update(float translation, int bottom, int visibleBottom, boolean imeVisible) {
        if (imeVisible) {
            float target = Math.min(0f, visibleBottom - (bottom - translation));
            if (target == 0f && !applied) return translation;
            applied = target != 0f;
            lastTranslation = target;
            return target;
        }
        if (!applied) return translation;
        applied = false;
        return Math.abs(translation - lastTranslation) < 0.5f ? 0f : translation;
    }
}

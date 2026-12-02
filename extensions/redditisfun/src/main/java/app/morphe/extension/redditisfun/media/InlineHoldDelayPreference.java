/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.extension.redditisfun.media;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.AttributeSet;

import java.text.NumberFormat;

import app.morphe.extension.shared.settings.LabeledSliderPreference;

public final class InlineHoldDelayPreference extends LabeledSliderPreference {
    private static final String KEY = "morphe_inline_hold_delay";
    private static final int MIN = 100, MAX = 1000, STEP = 50;

    public InlineHoldDelayPreference(Context context, AttributeSet attrs) {
        super(context, attrs, MIN, MAX, STEP);
    }

    static int delay(SharedPreferences preferences) {
        int value = preferences.getInt(KEY, 250);
        return Math.max(MIN, Math.min(MAX, value / STEP * STEP));
    }

    @Override protected int readValue() {
        return delay(getSharedPreferences());
    }

    @Override protected void saveValue(int value) {
        persistInt(value);
    }

    @Override protected String formatValue(int value) {
        return NumberFormat.getIntegerInstance().format(value) + " ms";
    }
}

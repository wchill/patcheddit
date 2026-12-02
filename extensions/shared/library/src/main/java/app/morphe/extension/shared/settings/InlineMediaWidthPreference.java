/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.extension.shared.settings;

import android.content.Context;
import android.util.AttributeSet;

import java.text.NumberFormat;

public final class InlineMediaWidthPreference extends LabeledSliderPreference {
    public InlineMediaWidthPreference(Context context, AttributeSet attrs) {
        super(context, attrs, InlineMediaLayout.MIN_WIDTH, InlineMediaLayout.MAX_WIDTH, InlineMediaLayout.STEP);
    }

    @Override protected int readValue() {
        return InlineMediaLayout.width(getSharedPreferences());
    }

    @Override protected void saveValue(int value) {
        persistString(Integer.toString(value));
    }

    @Override protected String formatValue(int value) {
        return NumberFormat.getPercentInstance().format(value / 100.0);
    }
}

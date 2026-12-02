/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.extension.boost.media;

import android.content.Context;
import android.util.AttributeSet;

import java.text.NumberFormat;

import app.morphe.extension.shared.settings.LabeledSliderPreference;

public final class ImageDismissSensitivityPreference extends LabeledSliderPreference {
    public ImageDismissSensitivityPreference(Context context, AttributeSet attrs) {
        super(context, attrs, ImageDismissTuning.NATIVE_VALUE, ImageDismissTuning.MAX_VALUE, 1);
    }

    @Override protected int readValue() {
        return ImageDismissTuning.selectedValue(getContext());
    }

    @Override protected void saveValue(int value) {
        persistInt(value);
    }

    @Override protected String formatValue(int value) {
        return NumberFormat.getIntegerInstance().format(value);
    }
}

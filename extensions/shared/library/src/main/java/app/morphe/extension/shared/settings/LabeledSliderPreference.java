/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.extension.shared.settings;

import android.content.Context;
import android.os.Build;
import android.preference.Preference;
import android.util.AttributeSet;
import android.view.View;
import android.widget.SeekBar;
import android.widget.TextView;

@SuppressWarnings("deprecation")
public abstract class LabeledSliderPreference extends Preference {
    private final int min, max, step;

    protected LabeledSliderPreference(Context context, AttributeSet attrs, int min, int max, int step) {
        super(context, attrs);
        this.min = min;
        this.max = max;
        this.step = step;
    }

    protected abstract int readValue();
    protected abstract void saveValue(int value);
    protected abstract String formatValue(int value);

    @Override protected void onBindView(View view) {
        super.onBindView(view);
        SeekBar slider = view.findViewById(android.R.id.progress);
        TextView label = view.findViewById(android.R.id.text1);
        slider.setOnSeekBarChangeListener(null);
        slider.setMax((max - min) / step);
        slider.setKeyProgressIncrement(1);
        slider.setProgress((readValue() - min) / step);
        showValue(slider, label, min + slider.getProgress() * step);
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (!fromUser || !isEnabled()) return;
                int value = min + progress * step;
                saveValue(value);
                showValue(bar, label, value);
            }

            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
    }

    private void showValue(SeekBar slider, TextView label, int value) {
        String text = formatValue(value);
        label.setText(text);
        if (Build.VERSION.SDK_INT >= 30) {
            slider.setContentDescription(getTitle());
            slider.setStateDescription(text);
        } else {
            slider.setContentDescription(getTitle() + ", " + text);
        }
    }
}

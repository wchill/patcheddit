/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.extension.shared.settings;

import android.content.Context;
import android.content.SharedPreferences;
import android.preference.ListPreference;
import android.text.Spanned;
import android.text.style.LeadingMarginSpan;

@SuppressWarnings("deprecation")
public final class InlineMediaLayout {
    public static final String WIDTH = "morphe_inline_width_percent";
    public static final String ALIGNMENT = "morphe_inline_alignment";
    private static final String LEGACY_LIMIT = "morphe_inline_limit_width";
    private static final String LEGACY_WIDTH = "morphe_inline_max_width";
    private static final int DEFAULT_WIDTH = 80;
    static final int MIN_WIDTH = 25;
    static final int MAX_WIDTH = 100;
    static final int STEP = 5;
    private final int percent;
    private final String alignment;

    private InlineMediaLayout(int percent, String alignment) {
        this.percent = percent;
        this.alignment = alignment;
    }

    public boolean sameAs(InlineMediaLayout other) {
        return percent == other.percent && alignment.equals(other.alignment);
    }

    public static InlineMediaLayout read(Context context) {
        SharedPreferences prefs = PatchSettings.preferences(context);
        return new InlineMediaLayout(width(prefs), prefs.getString(ALIGNMENT, "left"));
    }

    static int width(SharedPreferences prefs) {
        String saved = prefs.getString(WIDTH, "");
        if (saved.isEmpty()) {
            return prefs.getBoolean(LEGACY_LIMIT, false)
                    ? clamp(prefs.getInt(LEGACY_WIDTH, MAX_WIDTH)) : DEFAULT_WIDTH;
        }
        try {
            return clamp(Integer.parseInt(saved));
        } catch (NumberFormatException ignored) {
            return DEFAULT_WIDTH;
        }
    }

    private static int clamp(int percent) {
        return Math.max(MIN_WIDTH, Math.min(MAX_WIDTH, percent / STEP * STEP));
    }

    static void migrate(SharedPreferences prefs) {
        if (!prefs.contains(WIDTH) && prefs.getBoolean(LEGACY_LIMIT, false)) {
            prefs.edit().putString(WIDTH, Integer.toString(width(prefs))).apply();
        }
    }

    static void bindAlignment(ListPreference alignment) {
        alignment.setEntries(new String[]{"Left", "Center", "Right"});
        alignment.setEntryValues(new String[]{"left", "center", "right"});
    }

    public int maxWidth(int available) {
        return Math.max(1, (int) ((long) available * percent / 100));
    }

    public int left(int available, int mediaWidth) {
        int extra = Math.max(0, available - mediaWidth);
        if ("center".equals(alignment)) return extra / 2;
        return "right".equals(alignment) ? extra : 0;
    }

    public static int lineWidth(CharSequence text, int start, int end, int available) {
        if (text instanceof Spanned) {
            for (LeadingMarginSpan span : ((Spanned) text).getSpans(start, end, LeadingMarginSpan.class)) {
                available -= span.getLeadingMargin(true);
            }
        }
        return Math.max(1, available);
    }
}

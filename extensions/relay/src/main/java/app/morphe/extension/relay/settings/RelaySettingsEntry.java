/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.extension.relay.settings;

import android.content.Context;
import android.widget.AdapterView;
import android.widget.ListView;

import java.util.ArrayList;

import app.morphe.extension.shared.settings.MorpheSettings;
import reddit.news.data.DataPreferenceHeader;

public final class RelaySettingsEntry {
    private static final int PATCHEDDIT_ACTION = -1;

    private RelaySettingsEntry() {}

    public static void prepend(Context context, ArrayList<DataPreferenceHeader> rows) {
        rows.add(0, new DataPreferenceHeader(
                context.getString(MorpheSettings.resourceId(context, "string", "morphe_settings_title")),
                context.getString(MorpheSettings.resourceId(context, "string", "morphe_settings_summary")),
                MorpheSettings.resourceId(context, "drawable", "morphe_settings_icon"),
                PATCHEDDIT_ACTION));
    }

    public static boolean handleClick(Context context, AdapterView<?> parent, int position) {
        Object row = parent.getItemAtPosition(position);
        boolean patcheddit = row instanceof DataPreferenceHeader
                && ((DataPreferenceHeader) row).b() == PATCHEDDIT_ACTION;
        if (parent instanceof ListView) {
            ListView list = (ListView) parent;
            if (list.getChoiceMode() == ListView.CHOICE_MODE_SINGLE) {
                int key = MorpheSettings.resourceId(context, "id", "morphe_settings_entry");
                if (patcheddit) {
                    // Opening another activity does not change the native detail pane.
                    Object previous = list.getTag(key);
                    list.setItemChecked(previous instanceof Integer ? (Integer) previous : 1, true);
                } else {
                    list.setTag(key, position);
                }
            }
        }
        if (patcheddit) MorpheSettings.open(context);
        return patcheddit;
    }
}

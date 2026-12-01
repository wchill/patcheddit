/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.patches.reddit.customclients.redditisfun.misc.settings

import app.morphe.patches.reddit.customclients.AppCompatibility
import app.morphe.patches.reddit.customclients.ExtensionPatches
import app.morphe.patches.reddit.customclients.morphePreferencesPatch

@Suppress("unused")
val rifMorpheSettingsPatch = morphePreferencesPatch(
    "RIF", ExtensionPatches.RIF, AppCompatibility.RedditIsFun, "root_preferences",
    // The solid framework styles resolve colorPrimary while inflating. Let the shared
    // settings activity apply the host toolbar background after inflation instead.
    nativeSettingsTheme = mapOf(
        "android:actionBarStyle" to "@android:style/Widget.Material.ActionBar",
        "android:actionBarSplitStyle" to "@android:style/Widget.Material.ActionBar",
        // Legacy category headers and edit dialogs need colors that survive the theme copy.
        "android:colorAccent" to "?android:attr/textColorLink",
        "android:textColorLinkInverse" to "?android:attr/textColorLink",
    ),
)

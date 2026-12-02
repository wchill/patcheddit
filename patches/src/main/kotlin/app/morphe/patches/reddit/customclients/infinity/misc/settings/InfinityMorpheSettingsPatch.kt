/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.patches.reddit.customclients.infinity.misc.settings

import app.morphe.patches.reddit.customclients.AppCompatibility
import app.morphe.patches.reddit.customclients.ExtensionPatches
import app.morphe.patches.reddit.customclients.infinity.api.infinityLookupTransportPatch
import app.morphe.patches.reddit.customclients.morphePreferencesPatch

@Suppress("unused")
val infinityMorpheSettingsPatch = morphePreferencesPatch(
    "Infinity", ExtensionPatches.Infinity, AppCompatibility.Infinity,
    "main_preferences", nativeStyle = true,
    // Infinity's palette can omit the framework background and leave Material's surface unchanged.
    nativeSettingsTheme = mapOf(
        "android:windowBackground" to "?attr/backgroundColor",
        "colorSurface" to "?attr/backgroundColor",
    ),
    extraDependency = infinityLookupTransportPatch,
)

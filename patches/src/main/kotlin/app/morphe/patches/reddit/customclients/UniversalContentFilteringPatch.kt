/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.patches.reddit.customclients

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.document
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.returnEarly
import app.morphe.patches.all.misc.PatchCategory
import app.morphe.patches.reddit.customclients.baconreader.misc.settings.baconReaderMorpheSettingsPatch
import app.morphe.patches.reddit.customclients.boostforreddit.misc.settings.boostMorpheSettingsPatch
import app.morphe.patches.reddit.customclients.infinity.misc.settings.infinityMorpheSettingsPatch
import app.morphe.patches.reddit.customclients.joey.misc.settings.joeyMorpheSettingsPatch
import app.morphe.patches.reddit.customclients.redditisfun.misc.settings.rifMorpheSettingsPatch
import app.morphe.patches.reddit.customclients.relay.misc.settings.relayMorpheSettingsPatch
import app.morphe.patches.reddit.customclients.sync.syncforreddit.misc.settings.syncMorpheSettingsPatch
import app.morphe.util.inputStreamFromBundledResource

private fun universalContentFiltering(menu: Patch, compatible: Array<Compatibility>) = patch(
    name = "Universal content filtering",
    description = "Adds configurable local filters for posts and comment branches.",
    default = true,
) {
    category(PatchCategory.CONTENT_FILTERING)
    compatibleWith(*compatible)
    dependsOn(menu)

    execute {
        Fingerprint(
            definingClass = "Lapp/morphe/extension/shared/settings/FeedFilterSettings;",
            name = "isPatchIncluded",
            returnType = "Z",
            parameters = emptyList(),
        ).method.returnEarly(true)

        val packageName = document("AndroidManifest.xml").use { it.documentElement.getAttribute("package") }
        checkNotNull(inputStreamFromBundledResource("settings", "xml/morphe_feed_filters.xml")).use { input ->
            document(input).use { options ->
                document("res/xml/${morpheMenuResource(packageName)}.xml").use {
                    addFeedFilterPreferences(it, options)
                }
            }
        }
    }
}

val baconReaderContentFiltering = universalContentFiltering(baconReaderMorpheSettingsPatch, AppCompatibility.BaconReader)
val boostContentFiltering = universalContentFiltering(boostMorpheSettingsPatch, AppCompatibility.Boost)
val infinityContentFiltering = universalContentFiltering(infinityMorpheSettingsPatch, AppCompatibility.Infinity)
val joeyContentFiltering = universalContentFiltering(joeyMorpheSettingsPatch, AppCompatibility.JoeyForReddit)
val rifContentFiltering = universalContentFiltering(rifMorpheSettingsPatch, AppCompatibility.RedditIsFun)
val relayContentFiltering = universalContentFiltering(relayMorpheSettingsPatch, AppCompatibility.Relay)
val syncContentFiltering = universalContentFiltering(syncMorpheSettingsPatch, AppCompatibility.SyncForReddit)

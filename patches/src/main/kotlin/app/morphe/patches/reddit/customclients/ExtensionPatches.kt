package app.morphe.patches.reddit.customclients

import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.patch
import app.morphe.patches.reddit.customclients.boostforreddit.misc.extension.boostExtensionPatch
import app.morphe.patches.reddit.customclients.http.httpClientExtensionPatch
import app.morphe.patches.reddit.customclients.http.privateHttpExtensionPatch
import app.morphe.patches.reddit.customclients.redditisfun.fix.platinum.platinumAdSlotSafeguardPatch

object ExtensionPatches {
    private fun httpHook(client: ThingMetadataClient, extensionName: String, vararg hookedClasses: String): Patch =
        httpClientExtensionPatch(extensionName, *hookedClasses).withThingMetadata(client)

    internal val BaconReader = httpHook(ThingMetadataClient.BACON_READER, "baconreader", "Lcom/onelouder/baconreader/BaconReader;")
    internal val Boost = boostExtensionPatch.withThingMetadata(ThingMetadataClient.BOOST)
    internal val Infinity = privateHttpExtensionPatch(
        "infinity", "Lml/docilealligator/infinityforreddit/Infinity;", relocateClientHttp = true,
    ).withThingMetadata(ThingMetadataClient.INFINITY)
    internal val Joey = httpHook(ThingMetadataClient.JOEY, "joey", "Lo/o/joey/MyApplication;")
    internal val RIF = patch(default = false) {
        dependsOn(
            platinumAdSlotSafeguardPatch,
            httpHook(ThingMetadataClient.RIF, "redditisfun", "Lcom/andrewshu/android/reddit/RedditIsFunApplication;"),
        )
    }
    internal val Relay = httpHook(ThingMetadataClient.RELAY, "relay", "Lreddit/news/RelayApplication;")
    internal val Sync = httpHook(ThingMetadataClient.SYNC, "syncforreddit", "Lcom/laurencedawson/reddit_sync/RedditApplication;")
}

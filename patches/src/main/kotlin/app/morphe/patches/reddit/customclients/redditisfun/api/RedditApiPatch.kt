/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.patches.reddit.customclients.redditisfun.api

import app.morphe.patches.reddit.customclients.rifRAllPatch
import app.morphe.patches.reddit.customclients.redditisfun.feed.loadNextPageEarlyPatch
import app.morphe.patches.reddit.customclients.redditisfun.fix.apilookups.fixRedditApiLookups
import app.morphe.patches.reddit.customclients.redditisfun.fix.crosspostvideo.fixCrosspostVideoPatch
import app.morphe.patches.reddit.customclients.redditisfun.fix.gallery.fixFailedGalleryImagesPatch
import app.morphe.patches.reddit.customclients.redditisfun.fix.login.modifyLoginWebView
import app.morphe.patches.reddit.customclients.redditisfun.fix.morecomments.fixMoreComments
import app.morphe.patches.reddit.customclients.redditisfun.fix.slink.fixSLinksPatch
import app.morphe.patches.reddit.customclients.redditisfun.media.prefetchVideoPatch
import app.morphe.patches.reddit.customclients.redditApiPatch
import app.morphe.patches.reddit.customclients.legacySpoofClientPatch

@Suppress("unused")
val redditApiPatch = redditApiPatch(
    spoofClientPatch,
    modifyLoginWebView,
    guestListingsPatch,
    fixRedditApiLookups,
    fixFailedGalleryImagesPatch,
    fixMoreComments,
    fixSLinksPatch,
    rifRAllPatch,
    fixCrosspostVideoPatch,
    prefetchVideoPatch,
    loadNextPageEarlyPatch,
)

@Suppress("unused")
val legacySpoofClientPatch = legacySpoofClientPatch(redditApiPatch)

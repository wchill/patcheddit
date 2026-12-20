/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.patches.reddit.customclients.redditisfun.fix.crosspostvideo

import app.morphe.patcher.patch.classDefForEach
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patches.reddit.customclients.AppCompatibility
import app.morphe.patches.reddit.customclients.redditisfun.media.THREAD
import app.morphe.patches.reddit.customclients.redditisfun.media.resolveRedditVideoTargets
import app.morphe.patches.reddit.customclients.wrapMorpheHook

// A crossposted Reddit video keeps its stream URLs on the original post. RIF only caches a post's own
// video when it is opened, so a crosspost first downloads the original post's comment page to find them.
internal val fixCrosspostVideoPatch = patch {
    compatibleWith(*AppCompatibility.RedditIsFun)

    execute {
        val targets = resolveRedditVideoTargets(buildList { classDefForEach(::add) })
        wrapMorpheHook(mutableClassDefBy(THREAD), targets.remember, after = """
            invoke-virtual {p0}, ${targets.cacheKey}
            move-result-object v2
            if-eqz v2, :morphe_skip_after
            ${targets.videoOf("p0", "morphe_skip_after", "morphe_crosspost", own = "morphe_skip_after")}
            invoke-static {}, ${targets.cacheInstance}
            move-result-object v1
            invoke-virtual {v1, v2, v0}, ${targets.cacheStore}
        """)
    }
}

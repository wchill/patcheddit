/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.patches.reddit.customclients.redditisfun.media

import app.morphe.patcher.patch.classDefForEach
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patches.reddit.customclients.AppCompatibility
import app.morphe.patches.reddit.customclients.ExtensionPatches
import app.morphe.patches.reddit.customclients.redditisfun.bindings.RifNativeSku
import app.morphe.patches.reddit.customclients.redditisfun.bindings.resolveRifNativeSku
import app.morphe.patches.reddit.customclients.wrapMorpheHook

private const val PREFETCH = "Lapp/morphe/extension/redditisfun/media/VideoPrefetch;"

// The player fetches a video's manifest and track headers only after the tap. Fetch them when the
// post's row is shown, so the player finds them in memory.
internal val prefetchVideoPatch = patch {
    compatibleWith(*AppCompatibility.RedditIsFun)
    dependsOn(ExtensionPatches.RIF)

    execute {
        val definitions = buildList { classDefForEach(::add) }
        val targets = resolveRedditVideoTargets(definitions)
        val binders = if (resolveRifNativeSku(definitions) == RifNativeSku.FREE) "Le5/" else "Lf5/"
        // List rows and card rows are drawn by different binders.
        for ((owner, name, size) in listOf(Triple("${binders}u;", "s", 4), Triple("${binders}g;", "p", 3))) {
            val binder = mutableClassDefBy(owner)
            val bind = binder.methods.single { method ->
                method.name == name && method.returnType == "V" &&
                        method.parameterTypes.map(CharSequence::toString).let { it.size == size && it[1] == THREAD }
            }
            wrapMorpheHook(binder, bind, before = """
                ${targets.videoOf("p2", "morphe_skip_before", "morphe_prefetch")}
                invoke-virtual {v0}, ${targets.dashUrl}
                move-result-object v0
                invoke-static {v0}, $PREFETCH->onPostBound(Ljava/lang/String;)V
            """)
        }
    }
}

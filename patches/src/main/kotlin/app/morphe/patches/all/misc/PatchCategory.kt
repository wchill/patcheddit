/*
 * Copyright 2026 brealorg.
 *
 * See the included NOTICE file for GPLv3 §7(b) and §7(c) terms that apply to this code.
 * Adapted from https://github.com/brealorg/breal-morphe-patches (0226c2e).
 */

package app.morphe.patches.all.misc

/**
 * Groups shown in Morphe Manager's patch list. Manager sorts them alphabetically and lists
 * patches without a category above them.
 */
object PatchCategory {
    const val ADS = "Ads & tracking"
    const val ADVANCED = "Advanced"
    const val COMMENTS = "Comments & posting"
    const val CONTENT_FILTERING = "Content filtering"
    const val DIAGNOSTICS = "Diagnostics"
    const val FEED = "Feed"
    const val INTERFACE = "Interface"
    const val LINKS = "Links"
    const val LOGIN = "Login & API"
    const val MEDIA = "Media"
    const val NAVIGATION = "Navigation"
    const val UNDELETE = "Undelete"
}

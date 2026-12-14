/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.patches.reddit.customclients.boostforreddit.fix.gallery

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import app.morphe.patches.reddit.customclients.boostforreddit.bindings.BoostApi
import app.morphe.patches.reddit.customclients.boostforreddit.wrapHook
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod

private const val GALLERY_PREVIEWS = "Lapp/morphe/extension/boost/gallery/GalleryAnimatedPreview;"

internal fun installGalleryHostLifecycleHooks() {
    val gallery = mutableClassDefBy(BoostApi.GalleryActivity.type)
    val stop = "invoke-static {p0}, $GALLERY_PREVIEWS->stopHost(Ljava/lang/Object;)V"
    if (gallery.methods.any { it.name == "onStop" && it.parameterTypes.isEmpty() && it.returnType == "V" }) {
        Fingerprint(
            definingClass = gallery.type, name = "onStop", parameters = emptyList(), returnType = "V",
        ).wrapHook(before = stop)
    } else {
        // GalleryCommentsActivity inherits this host hook. Stock GalleryActivity has no onStop override.
        check(gallery.methods.add(ImmutableMethod(
            gallery.type, "onStop", emptyList(), "V", AccessFlags.PUBLIC.value,
            null, null, MutableMethodImplementation(1),
        ).toMutable().apply {
            addInstructions(0, """
                $stop
                invoke-super {p0}, ${checkNotNull(gallery.superclass)}->onStop()V
                return-void
            """)
        }))
    }
    Fingerprint(
        definingClass = gallery.type, name = "onResume", parameters = emptyList(), returnType = "V",
    ).wrapHook(after = "invoke-static {p0}, $GALLERY_PREVIEWS->resumeHost(Ljava/lang/Object;)V")
}

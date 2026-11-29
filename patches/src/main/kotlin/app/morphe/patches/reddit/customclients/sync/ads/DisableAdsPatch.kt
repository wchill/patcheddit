package app.morphe.patches.reddit.customclients.sync.ads

import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.PatchDefinition
import app.morphe.patcher.util.returnEarly
import app.morphe.patches.all.misc.PatchCategory
import app.morphe.patches.reddit.customclients.ExtensionPatches
import app.morphe.patches.reddit.customclients.morpheBytecodePatch

fun disableAdsPatch(block: PatchDefinition.() -> Unit = {}) = disableAdsPatch(ExtensionPatches.Sync, block)

fun disableAdsPatch(
    extensionPatch: Patch,
    block: PatchDefinition.() -> Unit = {},
) = morpheBytecodePatch(
    name = "Disable ads",
    default = true,
    extensionPatch = extensionPatch,
    category = PatchCategory.ADS,
) { setting ->
    execute {
        setting.patchMethod(IsAdsEnabledFingerprint) { returnEarly(false) }
    }

    block()
}

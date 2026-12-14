/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.patches.reddit.customclients.boostforreddit.fix.gallery

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.util.getReference
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import app.morphe.patches.reddit.customclients.boostforreddit.bindings.BoostApi
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

internal fun createProgressiveMediaSourceBridge(): MutableMethod {
    val original = BoostApi.ProgressiveMediaSourceFactory.createMediaSource.fingerprint().method
    val implementation = checkNotNull(original.implementation)
    val constructor = implementation.instructions.single {
        it.opcode == Opcode.INVOKE_DIRECT_RANGE && it.getReference<MethodReference>()?.name == "<init>"
    }.getReference<MethodReference>()!!
    val sourceFactory = constructor.parameterTypes[1].toString()
    val load = implementation.instructions.withIndex().single { (_, instruction) ->
        instruction.opcode == Opcode.IGET_OBJECT &&
            instruction.getReference<FieldReference>()?.type == BoostApi.DefaultDataSourceFactory.type
    }
    check(original.parameterTypes.size == 1 && original.parameterTypes[0] == constructor.parameterTypes[0])
    val bridge = ImmutableMethod(
        original.definingClass, "morpheCreateMediaSource",
        original.parameters + ImmutableMethodParameter(sourceFactory, null, null),
        original.returnType, original.accessFlags, null, null,
        ImmutableMethodImplementation(
            implementation.registerCount + 1, implementation.instructions,
            implementation.tryBlocks, implementation.debugItems,
        ),
    ).toMutable()
    // Appending an object parameter and a register leaves the original receiver/item registers unchanged.
    // The source constructor still accepts DataSource.Factory even though R8 narrowed the stock factory field.
    bridge.replaceInstruction(load.index, "move-object/from16 v${(load.value as TwoRegisterInstruction).registerA}, p2")
    check(mutableClassDefBy(original.definingClass).methods.add(bridge))
    return bridge
}

internal fun installProgressiveMediaSourceBridge() {
    val bridge = createProgressiveMediaSourceBridge()
    mutableClassDefBy("Lapp/morphe/extension/boost/media/GalleryPlayback;").methods.single {
        it.name == "progressiveSource"
    }.addInstructions(0, """
        invoke-virtual {p1, p2, p3}, $bridge
        move-result-object v0
        return-object v0
    """)
}

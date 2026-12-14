/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */
package app.morphe.patches.reddit.customclients.boostforreddit.fix.feed

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.util.getReference
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.reddit.customclients.boostforreddit.bindings.BoostApi
import app.morphe.patches.reddit.customclients.boostforreddit.bindings.BoostMethodBinding
import app.morphe.patches.reddit.customclients.boostforreddit.wrapHook
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val AUTO = "Lapp/morphe/extension/boost/utils/BoostFilteredPageAutoLoad;"

private fun nativeBody(binding: BoostMethodBinding): MutableMethod {
    val owner = mutableClassDefBy(binding.type)
    var method = binding.fingerprint().method
    while (true) {
        val original = method.implementation!!.instructions.mapNotNull { it.getReference<MethodReference>() }
            .singleOrNull { it.definingClass == owner.type && it.name.startsWith("morpheOriginal_") &&
                it.parameterTypes.map(CharSequence::toString) == binding.parameters &&
                it.returnType == binding.returnType } ?: return method
        method = owner.methods.single { it.name == original.name &&
            it.parameterTypes.map(CharSequence::toString) == binding.parameters }
    }
}

internal fun installFilteredPageNativeHooks() {
    BoostApi.RedditJraw.loadSubmissions.fingerprint().wrapHook(
        before = "invoke-static {p1}, $AUTO->beginLoad(Lnet/dean/jraw/paginators/Paginator;)V",
        after = "invoke-static {p1, v0}, $AUTO->finishLoad(Lnet/dean/jraw/paginators/Paginator;Ljava/util/List;)V",
    )
    for (binding in listOf(BoostApi.SubmissionRecyclerViewFragment.setSubmissions,
        BoostApi.SubmissionRecyclerViewFragment.appendSubmissions)) {
        val method = nativeBody(binding)
        val code = method.implementation!!.instructions
        val filter = code.withIndex().single { (_, instruction) ->
            val ref = instruction.getReference<MethodReference>()
            ref?.definingClass == BoostApi.ThingFragment.type &&
                ref.parameterTypes.map(CharSequence::toString) == listOf("Ljava/util/ArrayList;", "Ljava/util/ArrayList;") &&
                ref.returnType == "Ljava/util/ArrayList;"
        }.index
        val result = method.getInstruction<OneRegisterInstruction>(filter + 1)
        check(result.opcode == Opcode.MOVE_RESULT_OBJECT)
        val posts = code.withIndex().filter { (_, instruction) ->
            instruction.getReference<MethodReference>()?.toString() ==
                "Landroid/view/View;->post(Ljava/lang/Runnable;)Z"
        }
        check(posts.size == 1)
        for ((index, instruction) in posts.asReversed()) {
            val call = instruction as FiveRegisterInstruction
            method.replaceInstruction(index,
                "invoke-static {v${call.registerC}, v${call.registerD}}, $AUTO->postViewportFill(Landroid/view/View;Ljava/lang/Runnable;)Z")
        }
        method.addInstructions(filter + 2,
            "invoke-static {p0, p1, v${result.registerA}}, $AUTO->onNativePage(Ljava/lang/Object;Ljava/util/List;Ljava/util/List;)V")
    }
}

internal fun installFilteredPageManualActionHook(method: MutableMethod) {
    val index = method.implementation!!.instructions.withIndex().single { (_, instruction) ->
        val ref = instruction.getReference<MethodReference>()
        ref?.definingClass == BoostApi.Snackbar.type &&
            ref.parameterTypes.map(CharSequence::toString) == listOf("I", "Landroid/view/View\$OnClickListener;")
    }.index
    val action = method.getInstruction<FiveRegisterInstruction>(index).registerE
    method.addInstructions(index, """
        invoke-static {v$action}, $AUTO->manualAction(Landroid/view/View${'$'}OnClickListener;)Landroid/view/View${'$'}OnClickListener;
        move-result-object v$action
    """)
}

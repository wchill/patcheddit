/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.patches.reddit.customclients.boostforreddit.fix.inlinemedia

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.util.proxy.mutableTypes.MutableField.Companion.toMutable
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import app.morphe.patcher.util.getReference
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.patches.all.misc.PatchCategory
import app.morphe.patches.reddit.customclients.AppCompatibility
import app.morphe.patches.reddit.customclients.ExtensionPatches
import app.morphe.patches.reddit.customclients.boostforreddit.bindings.BoostApi
import app.morphe.patches.reddit.customclients.boostforreddit.wrapHook
import app.morphe.patches.reddit.customclients.morpheBytecodePatch
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.immutable.ImmutableField
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod

private const val INLINE = "Lapp/morphe/extension/boost/media/InlineMedia;"
private const val COMMENTS = "Lcom/rubenmayayo/reddit/ui/comments/CommentsActivity;"

@Suppress("unused")
val loadAllInlineMediaPatch = morpheBytecodePatch(
    name = "Load all inline media",
    description = "Displays every linked image or GIF immediately after its link in comments and text posts.",
    extensionPatch = ExtensionPatches.Boost,
    category = PatchCategory.MEDIA,
    optionsResource = "morphe_boost_inline_media",
    resourceDirectory = "boost",
) {
    compatibleWith(*AppCompatibility.Boost)
    execute {
        val linkMenu = mutableClassDefBy(BoostApi.LinkMenu.type)
        val gif = ImmutableField(linkMenu.type, "morpheInlineGifUrl", "Ljava/lang/String;",
            AccessFlags.PRIVATE.value, null, null, null).toMutable()
        check(linkMenu.fields.add(gif))
        val gifField = "${linkMenu.type}->${gif.name}:${gif.type}"
        val buildMenu = BoostApi.LinkMenu.linkBuildContextMenu.fingerprint().method
        val cacheRead = buildMenu.implementation!!.instructions.withIndex().single { (_, instruction) ->
            instruction.getReference<MethodReference>()?.let(BoostApi.InlineMediaUrlCache.cachedUrl::matches) == true
        }.index
        val resultIndex = cacheRead + 1
        val gifResult = buildMenu.getInstruction<OneRegisterInstruction>(resultIndex)
        check(gifResult.opcode == Opcode.MOVE_RESULT_OBJECT)
        buildMenu.addInstructionsWithLabels(resultIndex + 1, """
            if-nez v${gifResult.registerA}, :native_gif
            iget-object v${gifResult.registerA}, p0, $gifField
        """, ExternalLabel("native_gif", buildMenu.getInstruction(resultIndex + 1)))

        val extension = mutableClassDefBy(INLINE)
        val bridge = extension.methods.single { it.name == "showNativeLinkMenu" }
        val show = ImmutableMethod(linkMenu.type, "morpheShowInlineLinkMenu", bridge.parameters, "V",
            AccessFlags.PUBLIC.value or AccessFlags.STATIC.value, null, null, MutableMethodImplementation(5))
            .toMutable().apply {
                // R8 inlined the zero-argument constructor into Boost's own link menu factory.
                addInstructions(0, """
                    new-instance v0, ${linkMenu.type}
                    invoke-direct {v0}, Ljava/lang/Object;-><init>()V
                    iput-object p0, v0, ${BoostApi.LinkMenu.context}
                    iput-object p2, v0, ${BoostApi.LinkMenu.submission}
                    iput-object p3, v0, $gifField
                    invoke-virtual {v0, p1}, ${BoostApi.LinkMenu.linkBuildContextMenu}
                    return-void
                """)
            }
        check(linkMenu.methods.add(show))
        val openMenu = ImmutableMethod(bridge.definingClass, bridge.name, bridge.parameters, bridge.returnType,
            bridge.accessFlags, bridge.annotations, bridge.hiddenApiRestrictions, MutableMethodImplementation(4))
            .toMutable().apply {
                addInstructions(0, """
                    invoke-static {p0, p1, p2, p3}, $show
                    return-void
                """)
            }
        check(extension.methods.remove(bridge))
        check(extension.methods.add(openMenu))

        for (binding in listOf(BoostApi.TableTextView.setTextHtml, BoostApi.TableTextView.clearTextExtras)) {
            binding.fingerprint().wrapHook(before = """
                invoke-static {p0}, $INLINE->prepare(Landroid/widget/LinearLayout;)V
            """)
        }
        suppressNativeInlinePreview()
        for ((binding, body) in listOf(
            BoostApi.CommentViewHolder.bind to BoostApi.CommentViewHolder.commentTv,
            BoostApi.SubmissionViewHolder.bind to BoostApi.SubmissionViewHolder.selfTv,
        )) binding.fingerprint().wrapHook(after = """
            iget-object v0, p0, $body
            invoke-static {v0, p5}, $INLINE->bind(Landroid/widget/LinearLayout;Ljava/lang/Object;)V
        """)

        val swipeActivity = checkNotNull(classDefBy(COMMENTS).superclass)
        val committedSwipe = Fingerprint(
            returnType = "V",
            parameters = emptyList(),
            filters = listOf(methodCall(definingClass = swipeActivity, name = "finish", returnType = "V",
                parameters = emptyList(), opcode = Opcode.INVOKE_VIRTUAL)),
            custom = { _, owner -> owner.sourceFile == "ConfigPanelSlideListener.java" },
        ).method
        val finish = committedSwipe.implementation!!.instructions.withIndex().single { (_, instruction) ->
            instruction.getReference<MethodReference>()?.toString() == "$swipeActivity->finish()V"
        }
        val activity = (finish.value as Instruction35c).registerC
        require(activity == 1 && committedSwipe.implementation!!.registerCount == 2)
        // The native panel invokes this callback only after settling on a committed dismissal.
        committedSwipe.addInstructionsWithLabels(finish.index, """
            instance-of v0, v$activity, $COMMENTS
            if-eqz v0, :finish
            invoke-static {v$activity}, $INLINE->hideClosingPost(Landroid/app/Activity;)V
        """, ExternalLabel("finish", finish.value))
    }
}

internal fun suppressNativeInlinePreview() {
    val native = Fingerprint(
        definingClass = BoostApi.CommentViewHolder.type,
        strings = listOf("pref_comments_inline_media_mode"),
    ).method
    val preference = native.implementation!!.instructions.indexOfFirst {
        ((it as? ReferenceInstruction)?.reference as? StringReference)?.string == "pref_comments_inline_media_mode"
    }
    val read = native.getInstruction<ReferenceInstruction>(preference + 2)
    require(read.reference.toString() ==
        "Landroid/content/SharedPreferences;->getString(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;"
    ) { "Unsupported Boost inline-media preference reader" }
    val result = native.getInstruction<OneRegisterInstruction>(preference + 3)
    require(result.opcode == Opcode.MOVE_RESULT_OBJECT) { "Unsupported Boost inline-media preference gate" }
    // Replace only the native single-preview path, not the persisted Always/Wi-Fi/Tap/Never policy.
    native.addInstructions(preference + 4, """
        invoke-static {v${result.registerA}}, $INLINE->useNativePreview(Ljava/lang/String;)Ljava/lang/String;
        move-result-object v${result.registerA}
    """)
}

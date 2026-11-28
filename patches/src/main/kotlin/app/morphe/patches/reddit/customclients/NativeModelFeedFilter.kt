/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.patches.reddit.customclients

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.getReference
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod

private const val FILTER = "Lapp/morphe/extension/shared/fixes/feed/ModelFeedFilter;"
private const val HIDE_POST = "$FILTER->hidePost(Ljava/lang/Object;)Z"
private const val HIDE_COMMENT = "$FILTER->hideComment(Ljava/lang/Object;)Z"
private const val PRUNE_COMMENTS = "$FILTER->pruneComments(Ljava/util/List;)Z"
private const val JOEY_COMMENT_NODE = "Lnet/dean/jraw/models/CommentNode;"
private const val JOEY_CARRIER = "Lnet/dean/jraw/models/Comment;"

internal val boostModelFeedFilterPatch = patch(default = false) {
    execute {
        val post = "Lcom/rubenmayayo/reddit/models/reddit/SubmissionModel;"
        Fingerprint(
            definingClass = "Lcom/rubenmayayo/reddit/ui/fragments/m;",
            parameters = listOf(post),
            returnType = post,
            strings = listOf("pref_filter_subreddit", "pref_filter_domain", "pref_filter_keyword"),
        ).wrapMorpheHook(before = """
            invoke-static {p0}, $HIDE_POST
            move-result v0
            if-eqz v0, :morphe_native_filter
            const/4 v0, 0x0
            return-object v0
            :morphe_native_filter
        """.trimIndent())

        val comments = mutableClassDefBy("Lcom/rubenmayayo/reddit/models/reddit/CommentViewModel;")
        val depth = comments.fields.single { it.name == "Q" && it.type == "I" }
        comments.interfaces.add("${FILTER.dropLast(1)}\$CommentDepth;")
        comments.methods.add(ImmutableMethod(
            comments.type, "patchedditCommentDepth", emptyList(), "I", AccessFlags.PUBLIC.value,
            null, null, MutableMethodImplementation(2),
        ).toMutable().apply {
            addInstructions(0, "iget v0, p0, $depth\nreturn v0")
        })

        Fingerprint(
            parameters = listOf("Lnet/dean/jraw/models/CommentNode;"),
            returnType = "Ljava/util/ArrayList;",
            strings = listOf("im_the_submission"),
        ).wrapMorpheHook(after = "invoke-static {v0}, $PRUNE_COMMENTS")
    }
}

internal val baconModelFeedFilterPatch = patch(default = false) {
    execute {
        val posts = Fingerprint(
            definingClass = "Lcom/onelouder/baconreader/data/LinksetManager;", name = "fetchFilteredLinks",
            returnType = "V", parameters = listOf("Ljava/lang/Object;",
                "Lcom/onelouder/baconreader/data/LinksetKey;", "Ljava/util/List;"),
        ).method
        val postCast = posts.modelCast("Lcom/onelouder/baconreader/reddit/Link;")
        posts.skipFiltered(postCast + 1, posts.register(postCast), 8, HIDE_POST)

        val replies = Fingerprint(
            definingClass = "Lcom/onelouder/baconreader/data/ThreadManager;", name = "flattenReplies",
            returnType = "I", parameters = listOf("Ljava/util/List;", "I", "Ljava/util/List;"),
        ).method
        val commentCast = replies.modelCast("Lcom/onelouder/baconreader/reddit/Comment;")
        replies.skipFiltered(commentCast + 1, replies.register(commentCast), 3, HIDE_COMMENT)
    }
}

internal val joeyModelFeedFilterPatch = patch(default = false) {
    execute {
        val feed = Fingerprint(
            definingClass = "Lw8/j;", name = "Z", returnType = "V",
            parameters = listOf("Ljava/util/List;", "Z", "Z", "Z", "Z", "Z", "Ljava/lang/String;"),
        ).method
        val postCast = feed.modelCast("Lnet/dean/jraw/models/Submission;")
        feed.skipFiltered(postCast + 1, feed.register(postCast), 10, HIDE_POST)

        // Skip a hidden child before the native recursive tree builder visits its replies.
        val tree = Fingerprint(
            definingClass = "Lm9/b;", name = "G",
            parameters = listOf(JOEY_COMMENT_NODE), returnType = "Li8/b;",
        ).method
        val child = tree.modelCast(JOEY_COMMENT_NODE)
        tree.skipFiltered(child + 1, tree.register(child), 3, HIDE_COMMENT, unwrapJoey = true)

        val expand = Fingerprint(
            definingClass = "Lm9/b\$d;", name = "j", returnType = "V", parameters = listOf("Ljava/util/List;"),
        ).method
        val expandedChild = expand.modelCast(JOEY_COMMENT_NODE)
        expand.skipFiltered(expandedChild + 1, expand.register(expandedChild), 2, HIDE_COMMENT, unwrapJoey = true)
    }
}

private fun MutableMethod.modelCast(type: String): Int = implementation!!.instructions.withIndex().single { (_, insn) ->
    insn.opcode == Opcode.CHECK_CAST && insn.getReference<TypeReference>()?.type == type
}.index

private fun MutableMethod.register(index: Int): Int = getInstruction<OneRegisterInstruction>(index).registerA

private fun MutableMethod.skipFiltered(index: Int, model: Int, scratch: Int, filter: String, unwrapJoey: Boolean = false) {
    val loop = implementation!!.instructions.take(index).indexOfLast {
        it.getReference<MethodReference>()?.toString() == "Ljava/util/Iterator;->hasNext()Z"
    }
    check(loop >= 0)
    val call = if (unwrapJoey) """
        invoke-virtual {v$model}, $JOEY_COMMENT_NODE->p()$JOEY_CARRIER
        move-result-object v$scratch
        invoke-static {v$scratch}, $filter
    """.trimIndent() else "invoke-static {v$model}, $filter"
    addInstructionsWithLabels(index, """
        $call
        move-result v$scratch
        if-nez v$scratch, :morphe_next_thing
    """.trimIndent(), ExternalLabel("morphe_next_thing", getInstruction(loop)))
}

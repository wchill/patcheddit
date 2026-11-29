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
import app.morphe.patcher.util.proxy.mutableTypes.MutableField.Companion.toMutable
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableField
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

private const val FILTER = "Lapp/morphe/extension/shared/fixes/feed/ModelFeedFilter;"
internal const val COLLAPSE_COMMENT = "$FILTER->collapseComment(Ljava/lang/Object;)Z"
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

        val comment = "Lcom/rubenmayayo/reddit/models/reddit/CommentModel;"
        val fragment = mutableClassDefBy("Lcom/rubenmayayo/reddit/ui/comments/CommentsFragment;")
        val load = fragment.methods.single { method ->
            method.implementation?.instructions?.any {
                it.getReference<StringReference>()?.string == "pref_comments_collapse_collapsed"
            } == true
        }
        val code = load.implementation!!.instructions
        val stock = code.withIndex().single { (_, insn) ->
            insn.getReference<MethodReference>()?.toString() == "$comment->w()Z"
        }.index
        val row = (code[stock] as FiveRegisterInstruction).registerC
        val predicate = (code[stock + 1] as OneRegisterInstruction).registerA
        val collapse = code[stock + 2] as BuilderOffsetInstruction
        val collapseStart = code[collapse.target.location.index]
        check(collapse.opcode == Opcode.IF_NEZ &&
            collapseStart.getReference<FieldReference>()?.toString() == "${comments.type}->U:Z")
        load.addInstructionsWithLabels(stock, """
            invoke-static {v$row}, $COLLAPSE_COMMENT
            move-result v$predicate
            if-nez v$predicate, :native_collapse
        """.trimIndent(), ExternalLabel("native_collapse", collapseStart))

        // "Load more" inserts directly into the displayed list rather than running the
        // initial load's auto-collapse pass. Use the same native branch handler as a tap.
        val loadMore = fragment.methods.single {
            it.name == "k" && it.parameterTypes == listOf("I", "Ljava/util/ArrayList;") && it.returnType == "V"
        }
        val collapseBranch = fragment.methods.single {
            it.name == "i1" && it.parameterTypes == listOf("I") && it.returnType == "I"
        }
        val list = fragment.fields.single { it.name == "A" && it.type == "Ljava/util/ArrayList;" }
        wrapMorpheHook(fragment, loadMore, after = """
            move v0, p1
            invoke-virtual {p2}, Ljava/util/ArrayList;->size()I
            move-result v1
            add-int/2addr v1, v0
            :next
            if-ge v0, v1, :done
            iget-object v2, p0, $list
            invoke-virtual {v2, v0}, Ljava/util/ArrayList;->get(I)Ljava/lang/Object;
            move-result-object v2
            instance-of p1, v2, $comment
            if-eqz p1, :advance
            invoke-static {v2}, $COLLAPSE_COMMENT
            move-result p1
            if-eqz p1, :advance
            check-cast v2, $comment
            invoke-virtual {p0, v0}, $collapseBranch
            move-result p1
            iput p1, v2, ${comments.type}->S:I
            const/4 p1, 0x0
            iput-boolean p1, v2, ${comments.type}->T:Z
            const/4 p1, 0x1
            iput-boolean p1, v2, ${comments.type}->U:Z
            :advance
            add-int/lit8 v0, v0, 0x1
            goto :next
            :done
        """.trimIndent())
    }
}

internal val baconModelFeedFilterPatch = patch(default = false) {
    execute {
        val manager = "Lcom/onelouder/baconreader/data/ThreadManager;"
        val thread = "Lcom/onelouder/baconreader/data/ThreadManager\$Thread;"
        val thing = "Lcom/onelouder/baconreader/reddit/ThingData;"
        val posts = Fingerprint(
            definingClass = "Lcom/onelouder/baconreader/data/LinksetManager;", name = "fetchFilteredLinks",
            returnType = "V", parameters = listOf("Ljava/lang/Object;",
                "Lcom/onelouder/baconreader/data/LinksetKey;", "Ljava/util/List;"),
        ).method
        val postCast = posts.modelCast("Lcom/onelouder/baconreader/reddit/Link;")
        posts.skipFiltered(postCast + 1, posts.register(postCast), 8, HIDE_POST)

        val replies = Fingerprint(
            definingClass = manager, name = "flattenReplies",
            returnType = "I", parameters = listOf("Ljava/util/List;", "I", "Ljava/util/List;"),
        ).method
        val commentCast = replies.modelCast("Lcom/onelouder/baconreader/reddit/Comment;")
        replies.skipFiltered(commentCast + 1, replies.register(commentCast), 3, HIDE_COMMENT)

        val owner = mutableClassDefBy(manager)
        val threadClass = mutableClassDefBy(thread)
        val buildRows = owner.methods.single { it.name == "createData" && it.parameterTypes == listOf(thread) }
        val code = buildRows.implementation!!.instructions
        val parentLookup = code.withIndex().single { (_, insn) ->
            insn.getReference<MethodReference>()?.toString() ==
                "$manager->getParentId($thing)Ljava/lang/String;"
        }
        val collapsed = code.mapNotNull { it.getReference<MethodReference>() }.single {
            it.definingClass == thread && it.parameterTypes == listOf(thread) && it.returnType == "Ljava/util/Set;"
        }
        val seen = "$thread->morpheAutoCollapsed:Ljava/util/Set;"
        check(threadClass.fields.add(ImmutableField(thread, "morpheAutoCollapsed", "Ljava/util/Set;",
            0, null, null, null).toMutable()))
        val initialize = ImmutableMethod(manager, "morpheAutoCollapse",
            listOf(thread, thing).map { ImmutableMethodParameter(it, null, null) }, "V",
            AccessFlags.PRIVATE.value or AccessFlags.STATIC.value, null, null, MutableMethodImplementation(4))
            .toMutable().apply {
                addInstructions(0, """
                    invoke-static {p1}, $COLLAPSE_COMMENT
                    move-result v0
                    if-eqz v0, :done
                    iget-object v0, p1, $thing->id:Ljava/lang/String;
                    if-eqz v0, :done
                    iget-object v1, p0, $seen
                    if-nez v1, :check_seen
                    new-instance v1, Ljava/util/HashSet;
                    invoke-direct {v1}, Ljava/util/HashSet;-><init>()V
                    iput-object v1, p0, $seen
                    :check_seen
                    invoke-interface {v1, v0}, Ljava/util/Set;->add(Ljava/lang/Object;)Z
                    move-result v1
                    if-eqz v1, :done
                    invoke-static {p0}, $collapsed
                    move-result-object v1
                    invoke-interface {v1, v0}, Ljava/util/Set;->add(Ljava/lang/Object;)Z
                    :done
                    return-void
                """.trimIndent())
            }
        check(owner.methods.add(initialize))
        val row = (parentLookup.value as FiveRegisterInstruction).registerC
        // Seed the set checked by the stock projection only once, so a user can expand it.
        buildRows.addInstructions(parentLookup.index, "invoke-static {p0, v$row}, $initialize")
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

        val row = mutableClassDefBy("Lm9/g;")
        val transition = row.methods.single {
            it.name == "v" && it.parameterTypes == listOf("Ln9/b;") && it.returnType == "V"
        }
        val state = "Lm9/p;->a:Ln9/b;"
        wrapMorpheHook(row, transition, before = """
            iget-object v0, p0, $state
            if-nez v0, :done
            invoke-static {}, Ln9/g;->e()Ln9/b;
            move-result-object v0
            if-ne p1, v0, :done
            invoke-virtual {p0}, ${row.type}->e()$JOEY_COMMENT_NODE
            move-result-object v0
            if-eqz v0, :done
            invoke-virtual {v0}, $JOEY_COMMENT_NODE->p()$JOEY_CARRIER
            move-result-object v0
            invoke-static {v0}, $COLLAPSE_COMMENT
            move-result v0
            if-eqz v0, :done
            invoke-static {}, Ln9/c;->e()Ln9/c;
            move-result-object p1
            :done
        """.trimIndent())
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

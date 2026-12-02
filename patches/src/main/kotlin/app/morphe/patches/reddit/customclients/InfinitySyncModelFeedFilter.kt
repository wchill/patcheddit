/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.patches.reddit.customclients

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.getReference
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction10x
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction22c
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction22b
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

private const val FILTER = "Lapp/morphe/extension/shared/fixes/feed/ModelFeedFilter;"
private const val INFINITY_POST_FILTER = "Lml/docilealligator/infinityforreddit/postfilter/PostFilter;"
private const val INFINITY_COMMENT_FILTER = "Lml/docilealligator/infinityforreddit/commentfilter/CommentFilter;"
private const val JSON = "Lorg/json/JSONObject;"
private const val LIST = "Ljava/util/List;"
private const val ARRAY_LIST = "Ljava/util/ArrayList;"
private const val CURSOR = "Landroid/database/Cursor;"
private const val STRING = "Ljava/lang/String;"
private const val SYNC_CURSOR = "Lapp/morphe/extension/syncforreddit/SyncModelFeedCursor;"

internal val syncThingParserFingerprint = Fingerprint(
    isStatic = true, returnType = "V",
    parameters = listOf("Landroid/content/Context;", "I", JSON, ARRAY_LIST, "I", "Z", "Z", STRING),
    strings = listOf("comment_filtered", "Flair filter excluded a post!"),
)

internal val infinityModelFeedFilterPatch = patch(default = false) {
    execute {
        val postGate = mutableClassDefBy(INFINITY_POST_FILTER).methods.single {
            AccessFlags.STATIC.isSet(it.accessFlags) && it.returnType == "Z" &&
                it.parameterTypes.size == 2 && it.parameterTypes[0].startsWith("L") &&
                it.parameterTypes[1] == INFINITY_POST_FILTER
        }
        check(postGate.implementation!!.registerCount > 2)
        // All callers use true to append to a listing, not to open a single post.
        postGate.addInstructionsWithLabels(
            0, """
                invoke-static/range {p0 .. p0}, $FILTER->hidePost(Ljava/lang/Object;)Z
                move-result v0
                if-eqz v0, :stock_post_filter
                const/4 v0, 0x0
                return v0
            """,
            ExternalLabel("stock_post_filter", postGate.getInstruction(0)),
        )

        val factory = Fingerprint(
            parameters = listOf(JSON, "I"),
            strings = listOf("author_flair_text", "score_hidden"),
            custom = { method, _ -> AccessFlags.STATIC.isSet(method.accessFlags) && method.returnType.startsWith("L") },
        ).method
        val commentModel = factory.returnType
        val comments = mutableClassDefBy(factory.definingClass)
        val parse = comments.methods.single {
            it.returnType == "V" && it.parameterTypes ==
                listOf("Lorg/json/JSONArray;", ARRAY_LIST, ARRAY_LIST, "I", INFINITY_COMMENT_FILTER)
        }
        parse.skipHiddenInfinityComment(commentModel)
        val parseCode = parse.implementation!!.instructions
        val flagWrite = parseCode.withIndex().last { (_, insn) ->
            insn.opcode == Opcode.IPUT_BOOLEAN && insn.getReference<FieldReference>()?.definingClass == commentModel
        }
        val flag = flagWrite.value.getReference<FieldReference>()!!
        val (stockFlag, row) = (flagWrite.value as TwoRegisterInstruction).let { it.registerA to it.registerB }
        // The no-replies path jumps directly to the flag write.
        parse.implementation!!.replaceInstruction(flagWrite.index, BuilderInstruction10x(Opcode.NOP))
        parse.addInstructions(flagWrite.index + 1, """
            invoke-static {v$row, v$stockFlag}, $FILTER->collapseComment(Ljava/lang/Object;Z)Z
            move-result v$stockFlag
            iput-boolean v$stockFlag, v$row, $flag
        """.trimIndent())

        // Expanded replies are assembled first, then recounted before flattening. Prune both
        // the roots and each child list before counting so expanded and collapsed views agree.
        val recount = comments.methods.single { method ->
            method.returnType == "V" && method.parameterTypes.singleOrNull() in listOf(LIST, ARRAY_LIST) &&
                method.implementation?.instructions?.any {
                    it.opcode == Opcode.CHECK_CAST && it.getReference<TypeReference>()?.type == commentModel
                } == true && method.implementation!!.instructions.any {
                    it.getReference<MethodReference>()?.toString() == method.toString()
                }
        }
        val countRef = recount.implementation!!.instructions.mapNotNull { it.getReference<MethodReference>() }.single {
            it.definingClass == comments.type && it.parameterTypes == listOf(commentModel) && it.returnType == "I"
        }
        val count = comments.methods.single { it.toString() == countRef.toString() }
        val countCode = count.implementation!!.instructions
        val (childrenRead, childrenRegister) = when (countCode[0].opcode) {
            Opcode.IGET_OBJECT -> {
                val field = countCode[0].getReference<FieldReference>()!!
                check(field.definingClass == commentModel && field.type == ARRAY_LIST)
                0 to (countCode[0] as OneRegisterInstruction).registerA
            }
            Opcode.INVOKE_VIRTUAL -> {
                val getter = countCode[0].getReference<MethodReference>()!!
                check(getter.definingClass == commentModel && getter.parameterTypes.isEmpty() && getter.returnType == ARRAY_LIST)
                check(countCode[1].opcode == Opcode.MOVE_RESULT_OBJECT)
                1 to (countCode[1] as OneRegisterInstruction).registerA
            }
            else -> error("Could not identify Infinity's comment children in $count")
        }
        count.addInstruction(childrenRead + 1,
            "invoke-static/range {v$childrenRegister .. v$childrenRegister}, $FILTER->pruneComments($LIST)Z")
        val modelRegister = count.implementation!!.registerCount - 1
        check(modelRegister <= 15 && childrenRegister != modelRegister)
        // The native flattener keeps the flagged row but defers adding its replies.
        count.addInstructionsWithLabels(0, """
            invoke-static/range {p0 .. p0}, $COLLAPSE_COMMENT
            move-result v$childrenRegister
            if-eqz v$childrenRegister, :count_replies
            iput-boolean v$childrenRegister, p0, $flag
        """.trimIndent(), ExternalLabel("count_replies", countCode[0]))
        recount.addInstruction(0, "invoke-static/range {p0 .. p0}, $FILTER->pruneComments($LIST)Z")
    }
}

private fun MutableMethod.skipHiddenInfinityComment(commentModel: String) {
    val code = implementation!!.instructions
    val factory = code.indexOfFirst { instruction ->
        instruction.opcode == Opcode.INVOKE_STATIC && instruction.getReference<MethodReference>()?.let {
            it.definingClass == definingClass && it.parameterTypes == listOf(JSON, "I") && it.returnType == commentModel
        } == true
    }
    check(factory >= 0 && code[factory + 1].opcode == Opcode.MOVE_RESULT_OBJECT)
    val model = (code[factory + 1] as OneRegisterInstruction).registerA
    val insertion = factory + 2
    val scratch = when (code[insertion].opcode) {
        Opcode.IGET -> {
            // 8.3.x inlines the native filter's comparisons.
            check(code[insertion].getReference<FieldReference>()?.definingClass == commentModel)
            (code[insertion] as OneRegisterInstruction).registerA
        }
        Opcode.INVOKE_STATIC -> {
            val native = code[insertion] as FiveRegisterInstruction
            check(code[insertion].getReference<MethodReference>()?.definingClass == INFINITY_COMMENT_FILTER)
            check(native.registerCount == 2 && code[insertion + 1].opcode == Opcode.MOVE_RESULT)
            (code[insertion + 1] as OneRegisterInstruction).registerA.also {
                check(it != native.registerC && it != native.registerD)
            }
        }
        else -> error("Could not identify Infinity's native comment filter in $this")
    }
    val displayMode = code.withIndex().single { (_, instruction) ->
        instruction.getReference<FieldReference>()?.let {
            it.definingClass == INFINITY_COMMENT_FILTER && it.name == "displayMode" && it.type == "I"
        } == true
    }.index
    val branch = when (code[displayMode + 1].opcode) {
        Opcode.IF_EQZ -> code[displayMode + 1]
        Opcode.IF_NEZ -> code[displayMode + 2].also { check(it.opcode == Opcode.GOTO || it.opcode == Opcode.GOTO_16) }
        else -> error("Could not identify Infinity's comment skip branch in $this")
    } as BuilderOffsetInstruction
    val nextComment = branch.target.location.index
    check(scratch != model && code[nextComment].opcode == Opcode.ADD_INT_LIT8)
    addInstructionsWithLabels(
        insertion, """
            invoke-static/range {v$model .. v$model}, $FILTER->hideComment(Ljava/lang/Object;)Z
            move-result v$scratch
            if-nez v$scratch, :skip_comment
        """,
        ExternalLabel("skip_comment", code[nextComment]),
    )
}

internal val syncModelFeedFilterPatch = patch(default = false) {
    execute {
        val parse = syncThingParserFingerprint.matchAll(1..1).single().method
        val code = parse.implementation!!.instructions
        val commentFlag = code.indexOfFirst { it.getReference<StringReference>()?.string == "comment_filtered" }
        val stockFlair = code.indexOfFirst {
            it.getReference<StringReference>()?.string == "Flair filter excluded a post!"
        }
        val bypassRegister = parse.implementation!!.registerCount - 2
        val bypass = (commentFlag + 1 until stockFlair).single { index ->
            val instruction = code[index]
            instruction.opcode == Opcode.IF_NEZ &&
                (instruction as OneRegisterInstruction).registerA == bypassRegister &&
                (instruction as BuilderOffsetInstruction).target.location.index > stockFlair
        }
        val stockPostFilter = bypass + 1
        // The native bypass protects the thread header. The listing name additionally
        // separates feed posts from edit responses that also run through this parser.
        parse.addInstructionsWithLabels(
            stockPostFilter, """
                move/from16 v0, p1
                const/4 v4, 0x3
                if-ne v0, v4, :stock_post_filter
                move-object/from16 v0, p7
                if-eqz v0, :stock_post_filter
                invoke-static {v2}, $FILTER->hidePostData($JSON)Z
                move-result v0
                if-eqz v0, :stock_post_filter
                return-void
            """,
            ExternalLabel("stock_post_filter", code[stockPostFilter]),
        )

        val loadComments = Fingerprint(
            returnType = "V", parameters = listOf(CURSOR),
            strings = listOf("Cursor loaded: ", "CommentsPresenterImpl", "new_comment"),
        ).matchAll(1..1).single().method
        val comments = mutableClassDefBy(loadComments.definingClass)
        val loadCode = loadComments.implementation!!.instructions
        val setCursor = loadCode.mapNotNull { it.getReference<MethodReference>() }.single {
            it.definingClass == comments.type && it.parameterTypes == listOf(CURSOR) && it.returnType == "Z"
        }
        val previous = comments.methods.single { it.toString() == setCursor.toString() }
            .implementation!!.instructions.mapNotNull { it.getReference<FieldReference>() }
            .distinctBy { it.toString() }.single { it.definingClass == comments.type && it.type == CURSOR }
        val focus = loadCode.mapNotNull { it.getReference<FieldReference>() }
            .distinctBy { it.toString() }.single { it.definingClass == comments.type && it.type == STRING }
        // Supply the same cursor to the presenter, navigation, and adapter so visible positions
        // agree. The focus ID identifies an explicit comment lookup; leave those cursors alone.
        loadComments.addInstructions(0, """
            iget-object v0, p0, $previous
            iget-object v1, p0, $focus
            invoke-static {p1, v0, v1}, $SYNC_CURSOR->comments($CURSOR$CURSOR$STRING)$CURSOR
            move-result-object p1
        """)

        val request = Fingerprint(
            name = "parseNetworkResponse",
            strings = listOf("level", "collapsed", "childCount", "childIds"),
        ).matchAll(1..1).single().method
        val packRows = request.implementation!!.instructions.mapNotNull { it.getReference<MethodReference>() }.single {
            it.parameterTypes == listOf(LIST, STRING, "I") && it.returnType == "[Landroid/content/ContentValues;"
        }
        val collapse = mutableClassDefBy(request.definingClass).reuseSyncCollapse(request)
        val more = Fingerprint(
            name = "parseNetworkResponse",
            strings = listOf("things", "kind", "more"),
            custom = { method, _ -> method.implementation?.instructions?.any {
                it.getReference<MethodReference>()?.toString() == packRows.toString()
            } == true },
        ).matchAll(1..1).single().method
        val moreCode = more.implementation!!.instructions
        val packMore = moreCode.withIndex().single { (_, insn) ->
            insn.getReference<MethodReference>()?.toString() == packRows.toString()
        }
        val moreRows = (packMore.value as FiveRegisterInstruction).registerC
        val start = (moreCode[packMore.index - 2] as TwoRegisterInstruction).registerA
        more.addInstructions(packMore.index - 2, """
            const/4 v$start, 0x0
            invoke-static {v$moreRows, v$start}, $collapse
        """.trimIndent())
    }
}

private fun MutableClass.reuseSyncCollapse(request: MutableMethod): MutableMethod {
    val stock = request.implementation!!
    val code = stock.instructions.toList()
    val setting = code.indexOfFirst { it.getReference<FieldReference>()?.name == "commentsCollapseAllDefault" }
    val gate = code[setting + 1] as BuilderOffsetInstruction
    val exit = gate.target.location.index
    val startLoop = (code[setting + 11] as BuilderOffsetInstruction).target.location.index
    val endLookup = startLoop + 9
    val apply = (code[endLookup + 5] as BuilderOffsetInstruction).target.location.index
    val selected = (code[startLoop + 1] as FiveRegisterInstruction).registerC
    val (root, end) = (code[apply] as TwoRegisterInstruction).let { it.registerA to it.registerB }
    val rows = (code[endLookup] as FiveRegisterInstruction).registerC
    check(gate.opcode == Opcode.IF_EQZ && code[startLoop].opcode == Opcode.MOVE &&
        code[apply].opcode == Opcode.IF_EQ && (code[apply + 1] as Instruction22b).registerB == root &&
        (code[endLookup].getReference<MethodReference>()?.name == "size"))

    // Reuse the stock loop that records child IDs and marks descendants as collapsed.
    // Only the root selection and subtree boundaries are different from "collapse all."
    val collapse = ImmutableMethod(type, "morpheCollapseFilteredComments",
        listOf(ARRAY_LIST, "I").map { ImmutableMethodParameter(it, null, null) }, "V",
        AccessFlags.PUBLIC.value or AccessFlags.STATIC.value, null, null,
        ImmutableMethodImplementation(stock.registerCount, code, emptyList(), emptyList())).toMutable()
    val body = collapse.implementation!!
    for (index in code.lastIndex downTo exit + 1) body.removeInstruction(index)
    body.replaceInstruction(exit, BuilderInstruction10x(Opcode.RETURN_VOID))
    for (index in apply - 1 downTo endLookup) body.removeInstruction(index)
    for (index in startLoop - 1 downTo 0) body.removeInstruction(index)
    collapse.addInstructions(endLookup - startLoop, """
        invoke-static {v$rows, v$root}, $SYNC_CURSOR->collapseEnd(${LIST}I)I
        move-result v$end
    """.trimIndent())
    collapse.addInstructions(0, """
        move-object/from16 v$rows, p0
        invoke-static/range {p0 .. p1}, $SYNC_CURSOR->collapseStarts(${LIST}I)$ARRAY_LIST
        move-result-object v$selected
        const/4 v7, 0x1
        const/4 v8, 0x0
    """.trimIndent())
    check(methods.add(collapse))

    val focus = code[setting + 2].getReference<FieldReference>()!!
    val next = code[exit].getReference<FieldReference>()!!
    val (scratch, receiver) = (code[exit] as TwoRegisterInstruction).let { it.registerA to it.registerB }
    check(next.type == STRING && focus.type == STRING)
    // Both stock branches reach this point, even when the stock collapse-all option is off.
    stock.replaceInstruction(exit, BuilderInstruction10x(Opcode.NOP))
    val packRows = BuilderInstruction22c(Opcode.IGET_OBJECT, scratch, receiver, next)
    stock.addInstruction(exit + 1, packRows)
    request.addInstructionsWithLabels(exit + 1, """
        iget-object v$scratch, v$receiver, $focus
        invoke-static {v$scratch}, Landroid/text/TextUtils;->isEmpty(Ljava/lang/CharSequence;)Z
        move-result v$scratch
        if-eqz v$scratch, :pack_rows
        const/4 v$scratch, 0x1
        invoke-static {v$rows, v$scratch}, $collapse
    """.trimIndent(), ExternalLabel("pack_rows", packRows))
    return collapse
}

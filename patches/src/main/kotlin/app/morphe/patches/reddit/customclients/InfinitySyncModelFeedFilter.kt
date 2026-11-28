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
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

private const val FILTER = "Lapp/morphe/extension/shared/fixes/feed/ModelFeedFilter;"
private const val INFINITY_POST_FILTER = "Lml/docilealligator/infinityforreddit/postfilter/PostFilter;"
private const val INFINITY_COMMENT_FILTER = "Lml/docilealligator/infinityforreddit/commentfilter/CommentFilter;"
private const val JSON = "Lorg/json/JSONObject;"
private const val LIST = "Ljava/util/List;"
private const val ARRAY_LIST = "Ljava/util/ArrayList;"
private const val CURSOR = "Landroid/database/Cursor;"
private const val STRING = "Ljava/lang/String;"
private const val SYNC_COMMENTS = "Lya/d;"
private const val SYNC_CURSOR = "Lapp/morphe/extension/syncforreddit/SyncModelFeedCursor;"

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
        val parse = Fingerprint(
            definingClass = "Lc9/c;", returnType = "V",
            parameters = listOf("Landroid/content/Context;", "I", JSON, ARRAY_LIST, "I", "Z", "Z", STRING),
            strings = listOf("comment_filtered", "Flair filter excluded a post!"),
        ).method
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

        val comments = mutableClassDefBy(SYNC_COMMENTS)
        val loadComments = comments.methods.single {
            it.name == "b1" && it.parameterTypes == listOf(CURSOR) && it.returnType == "V"
        }
        check(loadComments.implementation!!.instructions.any {
            it.getReference<MethodReference>()?.toString() == "$SYNC_COMMENTS->g1($CURSOR)Z"
        })
        // Supply the same cursor to the presenter, navigation, and adapter so visible positions
        // agree. The focus ID identifies an explicit comment lookup; leave those cursors alone.
        loadComments.addInstructions(0, """
            iget-object v0, p0, $SYNC_COMMENTS->s:$CURSOR
            iget-object v1, p0, $SYNC_COMMENTS->d:$STRING
            invoke-static {p1, v0, v1}, $SYNC_CURSOR->comments($CURSOR$CURSOR$STRING)$CURSOR
            move-result-object p1
        """)
    }
}

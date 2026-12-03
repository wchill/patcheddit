/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.patches.reddit.customclients

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.classDefForEach
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.getReference
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patcher.util.proxy.mutableTypes.MutableField.Companion.toMutable
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.patches.reddit.customclients.redditisfun.bindings.RifNativeSku
import app.morphe.patches.reddit.customclients.redditisfun.bindings.resolveRifNativeSku
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction10x
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction12x
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.immutable.ImmutableField
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

private const val FILTER = "Lapp/morphe/extension/shared/fixes/feed/ModelFeedFilter;"
private const val CARRIER = "Lapp/morphe/extension/shared/requests/ThingMetadataCarrier;"
private const val CODEC = "Lapp/morphe/extension/shared/requests/ThingMetadata;"
private const val OBJECT = "Ljava/lang/Object;"
private const val STRING = "Ljava/lang/String;"
private const val MAP = "Ljava/util/Map;"
private const val LIST = "Ljava/util/List;"
private const val ARRAY_LIST = "Ljava/util/ArrayList;"
private const val JSON = "Lorg/json/JSONObject;"
private const val CONTEXT = "Landroid/content/Context;"
private const val INTENT = "Landroid/content/Intent;"
private const val URI = "Landroid/net/Uri;"
private const val TEXT_UTILS = "Landroid/text/TextUtils;"

private const val RELAY_RESPONSE = "Lreddit/news/oauth/reddit/model/RedditResponse;"
private const val RELAY_LISTING = "Lreddit/news/oauth/reddit/model/RedditListing;"
private const val RELAY_FRAGMENT = "Lreddit/news/WebAndCommentsFragment;"
private const val RELAY_COMMENT = "Lreddit/news/data/DataComment;"
private const val RELAY_MORE = "Lreddit/news/data/DataMore;"
private const val RIF_COMMENT = "Lcom/andrewshu/android/reddit/things/objects/CommentThing;"

internal val relayModelFeedFilterPatch = patch(default = false) {
    execute {
        val links = mutableClassDefBy("Lreddit/news/listings/links/LinksFragmentCommonRecyclerView;")
        val filter = links.methods.single {
            it.name in setOf("J2", "I2") && it.parameterTypes.singleOrNull() == RELAY_RESPONSE &&
                it.returnType == RELAY_RESPONSE
        }
        wrapMorpheHook(links, filter, after = """
            if-eqz v0, :done
            iget-object v1, v0, $RELAY_RESPONSE->data:$OBJECT
            instance-of v2, v1, $RELAY_LISTING
            if-eqz v2, :done
            check-cast v1, $RELAY_LISTING
            invoke-virtual {v1}, $RELAY_LISTING->getChildren()$LIST
            move-result-object v1
            invoke-static {v1}, $FILTER->prunePosts($LIST)Z
            :done
        """.trimIndent())

        // The thread screen uses DataComment from its own JSON parser, not Gson's RedditComment.
        val more = classDefBy(RELAY_MORE)
        val parent = more.fields.single {
            it.name == (if (filter.name == "J2") "f" else "e") && it.type == STRING
        }
        mutableClassDefBy(RELAY_COMMENT).addRelayCommentMetadata(parent)

        val download = mutableClassDefBy("Lreddit/news/WebAndCommentsFragment\$DownloadCommentsTask;")
        val load = download.method("h", "Ljava/lang/Void;", "[Ljava/lang/Void;")
        val calls = load.implementation!!.instructions
        val (flattenIndex, flatten) = calls.withIndex().single { (_, insn) ->
            insn.getReference<MethodReference>()?.toString() == "${download.type}->l(Lorg/json/JSONArray;I)V"
        }
        val intentAccessor = calls.mapNotNull { it.getReference<MethodReference>() }.distinctBy { it.toString() }.single {
            it.definingClass == RELAY_FRAGMENT && it.parameterTypes.singleOrNull() == RELAY_FRAGMENT &&
                it.returnType == INTENT
        }
        val fragmentField = download.fields.single { it.type == RELAY_FRAGMENT }
        val initialFilter = "morphePruneInitialComments"
        download.addFilterMethod(initialFilter, listOf(RELAY_FRAGMENT), "V", 4, """
            invoke-static {p0}, $intentAccessor
            move-result-object v0
            if-eqz v0, :done
            const-string v1, "CommentName"
            invoke-virtual {v0, v1}, $INTENT->getStringExtra($STRING)$STRING
            move-result-object v1
            invoke-static {v1}, $TEXT_UTILS->isEmpty(Ljava/lang/CharSequence;)Z
            move-result v1
            if-eqz v1, :done
            const-string v1, "Context"
            const/4 v2, 0x0
            invoke-virtual {v0, v1, v2}, $INTENT->getBooleanExtra(${STRING}Z)Z
            move-result v1
            if-nez v1, :done
            iget-object v0, p0, $RELAY_FRAGMENT->DummyCommentsHolder:$ARRAY_LIST
            invoke-static {v0}, $FILTER->pruneComments($LIST)Z
            :done
            return-void
        """.trimIndent())
        val receiver = (flatten as FiveRegisterInstruction).registerC
        val scratch = flatten.registerD
        // This runs once, before stock blocked-author processing; cancelled downloads skip it.
        load.addInstructions(flattenIndex + 1, """
            iget-object v$scratch, v$receiver, $fragmentField
            invoke-static {v$scratch}, ${download.type}->$initialFilter($RELAY_FRAGMENT)V
        """.trimIndent())

        val fragment = mutableClassDefBy(RELAY_FRAGMENT)
        val dummy = fragment.fields.single { it.name == "DummyCommentsHolder" && it.type == ARRAY_LIST }
        val collapse = fragment.addRelayCollapseHook(if (filter.name == "J2") "b3" else "T2", dummy)
        val publish = download.method("j", "V", "Ljava/lang/Void;")
        val preference = publish.implementation!!.instructions.withIndex().single { (_, insn) ->
            insn.getReference<FieldReference>()?.toString() ==
                "Lreddit/news/preferences/PrefData;->W0:Ljava/lang/String;"
        }
        // The list and hidden-comments bundle are both owned by the UI thread.
        publish.addInstructions(preference.index, """
            iget-object v1, p0, $fragmentField
            iget-object v2, v1, $dummy
            invoke-virtual {v1, v2}, $collapse
        """.trimIndent())

        val moreResults = "Lreddit/news/data/DataMoreResults;"
        val resultRows = classDefBy(moreResults).fields.single { it.type == ARRAY_LIST }
        val heightTask = mutableClassDefBy("Lreddit/news/WebAndCommentsFragment\$ComputeHeightTask;")
        val heightFragment = heightTask.fields.single { it.type == RELAY_FRAGMENT }
        val constructor = heightTask.method("<init>", "V", RELAY_FRAGMENT, moreResults, "I")
        val complete = constructor.implementation!!.instructions.indexOfLast { it.opcode == Opcode.RETURN_VOID }
        // Relay saves the fragment before reusing p1 to initialize its height counter.
        constructor.addInstructions(complete, """
            iget-object p1, p0, $heightFragment
            iget-object p2, p2, $resultRows
            invoke-virtual {p1, p2}, $collapse
        """.trimIndent())

        val expand = mutableClassDefBy("Lreddit/news/tasks/LoadMoreCommentsTask;")
            .method("h", "Ljava/lang/Void;", "[Ljava/lang/Void;")
        val messages = expand.implementation!!.instructions.withIndex().filter { (_, insn) ->
            insn.getReference<MethodReference>()?.toString() ==
                "Lreddit/news/data/DataMoreResults;-><init>($STRING$ARRAY_LIST)V"
        }
        check(messages.size == 2) // Success and error callbacks; filter only the assembled success list.
        val (resultIndex, result) = messages.first()
        val comments = (result as FiveRegisterInstruction).registerE
        expand.addInstructions(resultIndex, "invoke-static {v$comments}, $FILTER->pruneComments($LIST)Z")
    }
}

private fun MutableClass.addRelayCollapseHook(stockName: String, rows: FieldReference): MutableMethod {
    val stock = method(stockName, "V").implementation!!
    val collapsed = ImmutableMethod(type, "morpheCollapseFilteredComments",
        listOf(ImmutableMethodParameter(ARRAY_LIST, null, null)), "V",
        AccessFlags.PUBLIC.value or AccessFlags.FINAL.value, null, null,
        ImmutableMethodImplementation(7, stock.instructions, emptyList(), emptyList())).toMutable()
    val body = collapsed.implementation!!
    val code = body.instructions.toList()
    val (parent, child) = code.withIndex().filter { (_, insn) ->
        insn.opcode == Opcode.IGET && insn.getReference<FieldReference>()?.definingClass == RELAY_COMMENT
    }
    val parentRegs = parent.value as TwoRegisterInstruction
    val childReg = (child.value as TwoRegisterInstruction).registerA
    val nextParent = (code[parent.index + 1] as BuilderOffsetInstruction).target.location.index
    val endChildren = (code[child.index + 2] as BuilderOffsetInstruction).target.location.index
    val exit = (code.first { it.opcode == Opcode.IF_LTZ } as BuilderOffsetInstruction).target.location.index
    check(stock.registerCount == 5 && parentRegs.registerA == parentRegs.registerB &&
        parent.value.getReference<FieldReference>() == child.value.getReference<FieldReference>())
    // Keep Relay's own reverse traversal and hidden-comments bundle. Only its selection
    // of parents and the depth boundary differ from the stock "collapse all" command.
    // Keep the terminal return targeted by Relay's focused-comment guard.
    check(code.last().opcode == Opcode.RETURN_VOID)
    for (index in code.lastIndex - 1 downTo exit + 1) body.removeInstruction(index)
    body.replaceInstruction(exit, BuilderInstruction10x(Opcode.RETURN_VOID))
    for ((index, insn) in code.take(exit).withIndex()) {
        if (insn.getReference<FieldReference>()?.toString() == rows.toString()) {
            body.replaceInstruction(index, BuilderInstruction12x(Opcode.MOVE_OBJECT,
                (insn as TwoRegisterInstruction).registerA, 6))
        }
    }
    collapsed.addInstructionsWithLabels(child.index + 1, "if-le v$childReg, v5, :end_children",
        ExternalLabel("end_children", code[endChildren]))
    body.replaceInstruction(parent.index + 1, BuilderInstruction10x(Opcode.NOP))
    val parentReg = parentRegs.registerB
    collapsed.addInstructionsWithLabels(parent.index, """
        invoke-static {v$parentReg}, $COLLAPSE_COMMENT
        move-result v5
        if-eqz v5, :next_parent
        iget v5, v$parentReg, ${parent.value.getReference<FieldReference>()}
    """.trimIndent(), ExternalLabel("next_parent", code[nextParent]))
    // The original receiver stays in v4; v5 is available to hold the parent depth.
    collapsed.addInstructions(0, "move-object v4, p0")
    check(methods.add(collapsed))
    return collapsed
}

internal val rifModelFeedFilterPatch = patch(default = false) {
    execute {
        val threads = mutableClassDefBy("Lcom/andrewshu/android/reddit/threads/filter/b;")
        threads.method("e", "Z", URI)
        wrapMorpheHook(threads, threads.method("a", "Z", CONTEXT, LIST, URI), after = """
            if-eqz p2, :apply
            invoke-static {p2}, ${threads.type}->e($URI)Z
            move-result v1
            if-nez v1, :done
            :apply
            invoke-static {p1}, $FILTER->prunePosts($LIST)Z
            move-result v1
            or-int/2addr v0, v1
            :done
        """.trimIndent())

        // Both normal flattening and the "more children" loader call j0 before publishing rows.
        val platinum = resolveRifNativeSku(buildList { classDefForEach(::add) }) == RifNativeSku.PLATINUM
        val comments = mutableClassDefBy(if (platinum) "Lo2/r;" else "Ln2/r;")
        val prepare = comments.method("j0", "V", LIST, STRING, CONTEXT)
        val code = prepare.implementation!!.instructions
        val nativeCollapse = code.withIndex().first { (_, insn) ->
            insn.getReference<MethodReference>()?.let {
                it.definingClass == comments.type && it.name == "h0" && it.parameterTypes.size == 4
            } == true
        }
        val nativeTest = code[nativeCollapse.index - 3] as FiveRegisterInstruction
        val row = nativeTest.registerC
        val result = (code[nativeCollapse.index - 2] as OneRegisterInstruction).registerA
        val skipCollapse = code[nativeCollapse.index - 1] as BuilderOffsetInstruction
        check(nativeTest.getReference<MethodReference>()?.definingClass == RIF_COMMENT &&
            skipCollapse.opcode == Opcode.IF_EQZ)
        prepare.addInstructionsWithLabels(nativeCollapse.index - 1, """
            if-nez v$result, :native_collapse
            invoke-static {p1}, $TEXT_UTILS->isEmpty(Ljava/lang/CharSequence;)Z
            move-result v$result
            if-eqz v$result, :skip_collapse
            invoke-static {v$row}, $COLLAPSE_COMMENT
            move-result v$result
        """.trimIndent(), ExternalLabel("native_collapse", nativeCollapse.value),
            ExternalLabel("skip_collapse", code[skipCollapse.target.location.index]))
        val model = classDefBy(RIF_COMMENT)
        val hasMore = model.methods.single { it.name == (if (platinum) "K0" else "I0") && it.matches("Z") }
        val hasContinuation = model.methods.single { it.name == (if (platinum) "A0" else "x0") && it.matches("Z") }
        val parent = model.methods.single { it.name == (if (platinum) "F" else "K") && it.matches(STRING) }
        val linkMore = "morpheLinkMoreComments"
        comments.addFilterMethod(linkMore, listOf(LIST), "V", 7, """
            if-eqz p0, :done
            invoke-interface {p0}, $LIST->iterator()Ljava/util/Iterator;
            move-result-object v0
            :next
            invoke-interface {v0}, Ljava/util/Iterator;->hasNext()Z
            move-result v1
            if-eqz v1, :done
            invoke-interface {v0}, Ljava/util/Iterator;->next()$OBJECT
            move-result-object v1
            instance-of v2, v1, $RIF_COMMENT
            if-eqz v2, :next
            check-cast v1, $RIF_COMMENT
            invoke-virtual {v1}, $hasMore
            move-result v2
            if-nez v2, :more
            invoke-virtual {v1}, $hasContinuation
            move-result v2
            if-eqz v2, :next
            :more
            invoke-virtual {v1}, $parent
            move-result-object v2
            if-eqz v2, :next
            check-cast v1, $CARRIER
            invoke-interface {v1}, $CARRIER->$THING_METADATA_GETTER
            move-result-object v1
            const-string v3, "feedFilter"
            invoke-interface {v1, v3}, $MAP->containsKey($OBJECT)Z
            move-result v4
            if-nez v4, :next
            ${parentSnapshot(parent = "v2", key = "v4", result = "v5")}
            invoke-interface {v1, v3, v5}, $MAP->put($OBJECT$OBJECT)$OBJECT
            goto :next
            :done
            return-void
        """.trimIndent())
        wrapMorpheHook(comments, prepare, before = """
            invoke-static {p1}, $TEXT_UTILS->isEmpty(Ljava/lang/CharSequence;)Z
            move-result v0
            if-eqz v0, :done
            invoke-static {p0}, ${comments.type}->$linkMore($LIST)V
            invoke-static {p0}, $FILTER->pruneComments($LIST)Z
            :done
        """.trimIndent())
    }
}

private fun MutableClass.addRelayCommentMetadata(moreParent: FieldReference) {
    check(interfaces.add(CARRIER))
    val metadata = "$type->morpheFeedMetadata:$MAP"
    check(fields.add(ImmutableField(type, "morpheFeedMetadata", MAP, AccessFlags.PRIVATE.value,
        null, null, null).toMutable()))
    val more = fields.single { it.type == RELAY_MORE }
    addFilterMethod(THING_METADATA_GETTER.substringBefore('('), emptyList(), MAP, 4, """
        iget-object v0, p0, $metadata
        if-nez v0, :ready
        iget-object v1, p0, $more
        if-eqz v1, :empty
        iget-object v1, v1, $moreParent
        if-eqz v1, :empty
        ${parentSnapshot(parent = "v1", key = "v2", result = "v0")}
        const-string v2, "feedFilter"
        invoke-static {v2, v0}, Ljava/util/Collections;->singletonMap($OBJECT$OBJECT)$MAP
        move-result-object v0
        return-object v0
        :empty
        invoke-static {}, Ljava/util/Collections;->emptyMap()$MAP
        move-result-object v0
        :ready
        return-object v0
    """.trimIndent(), AccessFlags.PUBLIC.value)
    val decode = methods.single {
        it.returnType == "V" && it.parameterTypes == listOf(JSON, "I", STRING, "Lreddit/news/oauth/reddit/model/RedditAccount;")
    }
    wrapMorpheHook(this, decode, after = """
        const-string v0, "patchedditMetadata"
        invoke-virtual {p1, v0}, $JSON->optJSONObject($STRING)$JSON
        move-result-object v0
        if-eqz v0, :save
        invoke-static {v0}, $CODEC->decode($JSON)$MAP
        move-result-object v0
        :save
        iput-object v0, p0, $metadata
    """.trimIndent())
}

// A "more" row has no filterable content, but its parent connects it to a hidden branch.
private fun parentSnapshot(parent: String, key: String, result: String) = """
    const-string $key, "parent_id"
    invoke-static {$key, $parent}, Ljava/util/Collections;->singletonMap($OBJECT$OBJECT)$MAP
    move-result-object $result
""".trimIndent()

private fun MethodReference.matches(returns: String, vararg params: String): Boolean =
    returnType == returns && parameterTypes == params.toList()

private fun MutableClass.method(name: String, returns: String, vararg params: String): MutableMethod =
    methods.single { it.name == name && it.matches(returns, *params) }

private fun MutableClass.addFilterMethod(
    name: String,
    params: List<String>,
    returns: String,
    registers: Int,
    body: String,
    flags: Int = AccessFlags.PRIVATE.value or AccessFlags.STATIC.value,
) {
    val method = ImmutableMethod(type, name, params.map { ImmutableMethodParameter(it, null, null) }, returns,
        flags, null, null, MutableMethodImplementation(registers)).toMutable()
    method.addInstructions(0, body)
    check(methods.add(method))
}

/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.patches.reddit.customclients.boostforreddit.fix.morecomments

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.getReference
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import app.morphe.patches.reddit.customclients.AppCompatibility
import app.morphe.patches.reddit.customclients.ExtensionPatches
import app.morphe.patches.reddit.customclients.boostforreddit.bindings.BoostApi
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

private const val LOAD_MORE = "Lcom/rubenmayayo/reddit/models/reddit/LoadMoreModel;"
private const val ARRAY_LIST = "Ljava/util/ArrayList;"
private const val COLLECTION = "Ljava/util/Collection;"
private const val OBJECT = "Ljava/lang/Object;"
private const val REMOVE_ALL = "$ARRAY_LIST->removeAll($COLLECTION)Z"

internal val fixMoreCommentsPatch = patch(default = false) {
    compatibleWith(*AppCompatibility.Boost)
    dependsOn(ExtensionPatches.Boost)

    execute {
        val fragment = mutableClassDefBy(BoostApi.CommentsFragment.type)
        // The feed-filter patch can move this implementation behind its own wrapper.
        val insert = fragment.methods.single { method ->
            method.parameterTypes == listOf("I", ARRAY_LIST) && method.returnType == "V" &&
                method.implementation?.instructions?.any {
                    it.getReference<MethodReference>()?.toString() == REMOVE_ALL
                } == true
        }
        val fields = insert.implementation!!.instructions.mapNotNull { it.getReference<FieldReference>() }
        val rows = fields.distinct().single { it.definingClass == fragment.type && it.type == ARRAY_LIST }
        val callback = Fingerprint(
            name = "onPostExecute",
            returnType = "V",
            parameters = listOf(OBJECT),
            custom = { method, owner ->
                owner.fields.any { it.type == LOAD_MORE } && method.implementation?.instructions?.any {
                    val target = it.getReference<MethodReference>()
                    it.opcode == Opcode.INVOKE_INTERFACE && target?.parameterTypes == listOf("I", ARRAY_LIST) &&
                        target.returnType == "V"
                } == true
            },
        )
        val result = callback.method
        val instructions = result.implementation!!.instructions
        val dispatchIndex = instructions.indices.single { index ->
            val insn = instructions[index]
            val ref = insn.getReference<MethodReference>()
            insn.opcode == Opcode.INVOKE_INTERFACE && ref?.parameterTypes == listOf("I", ARRAY_LIST) &&
                ref.returnType == "V"
        }
        val dispatch = instructions[dispatchIndex] as FiveRegisterInstruction
        val target = dispatch.getReference<MethodReference>()!!
        check(target.definingClass in fragment.interfaces)
        val oldIndex = (0 until dispatchIndex).single { index ->
            val insn = instructions[index]
            insn.opcode == Opcode.IGET && (insn as TwoRegisterInstruction).registerA == dispatch.registerD &&
                insn.getReference<FieldReference>()?.definingClass == result.definingClass
        }
        val access = instructions[oldIndex] as TwoRegisterInstruction
        val placeholder = callback.classDef.fields.single { it.type == LOAD_MORE }
        val bridge = "${fragment.type}->patchedditInsertReplies(${target.definingClass}$LOAD_MORE$ARRAY_LIST)V"

        fragment.methods.add(ImmutableMethod(
            fragment.type, "patchedditInsertReplies",
            listOf(target.definingClass, LOAD_MORE, ARRAY_LIST).map { ImmutableMethodParameter(it, null, null) },
            "V", AccessFlags.PUBLIC.value or AccessFlags.STATIC.value, null, null, MutableMethodImplementation(7),
        ).toMutable().apply {
            addInstructions(0, """
                if-eqz p1, :done
                if-eqz p2, :done
                check-cast p0, ${fragment.type}
                iget-object v0, p0, $rows
                if-eqz v0, :done
                invoke-virtual {v0}, $ARRAY_LIST->size()I
                move-result v1
                const/4 v2, 0x0
                :find
                if-ge v2, v1, :done
                invoke-virtual {v0, v2}, $ARRAY_LIST->get(I)$OBJECT
                move-result-object v3
                if-eq v3, p1, :insert
                add-int/lit8 v2, v2, 0x1
                goto :find
                :insert
                invoke-interface {p0, v2, p2}, $target
                :done
                return-void
            """.trimIndent())
        })
        result.replaceInstruction(
            dispatchIndex, "invoke-static {v${dispatch.registerC}, v${dispatch.registerD}, v${dispatch.registerE}}, $bridge",
        )
        result.replaceInstruction(oldIndex, "iget-object v${access.registerA}, v${access.registerB}, $placeholder")

        val insertion = insert.implementation!!
        val removeAllIndex = insertion.instructions.indices.single {
            insertion.instructions[it].getReference<MethodReference>()?.toString() == REMOVE_ALL
        }
        val removeAll = insertion.instructions[removeAllIndex] as FiveRegisterInstruction
        check(removeAll.opcode == Opcode.INVOKE_VIRTUAL && removeAll.registerCount == 2)
        val removeDuplicates = "patchedditRemoveDuplicateReplies"
        val parameters = listOf(ARRAY_LIST, COLLECTION, fragment.type, "I")
        val receiver = insertion.registerCount - 3
        // Keep the native loop and its register types intact; only replace its deduplication call.
        fragment.methods.add(ImmutableMethod(
            fragment.type, removeDuplicates, parameters.map { ImmutableMethodParameter(it, null, null) },
            "Z", AccessFlags.PRIVATE.value or AccessFlags.STATIC.value, null, null, MutableMethodImplementation(6),
        ).toMutable().apply {
            addInstructions(0, """
                iget-object v0, p2, $rows
                invoke-virtual {v0, p3}, $ARRAY_LIST->get(I)$OBJECT
                move-result-object v0
                instance-of v1, v0, $LOAD_MORE
                if-eqz v1, :deduplicate
                invoke-interface {p1, v0}, $COLLECTION->remove($OBJECT)Z
                :deduplicate
                invoke-virtual {p0, p1}, $REMOVE_ALL
                move-result v0
                return v0
            """.trimIndent())
        })
        insert.replaceInstruction(removeAllIndex,
            "invoke-static {v${removeAll.registerC}, v${removeAll.registerD}, v$receiver, v${receiver + 1}}, " +
                "${fragment.type}->$removeDuplicates(${parameters.joinToString("")})Z")
    }
}

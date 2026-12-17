/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.patches.reddit.customclients.boostforreddit.fix.video

import app.morphe.patcher.Fingerprint
import app.morphe.patches.reddit.customclients.AppCompatibility
import app.morphe.patches.reddit.customclients.COMMENT_VIDEO_LINKS
import app.morphe.patches.reddit.customclients.ExtensionPatches
import app.morphe.patches.reddit.customclients.fixCommentVideoLinksPatch
import app.morphe.patches.reddit.customclients.wrapMorpheHook
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

@Suppress("unused")
val fixCommentVideoLinksPatch =
    fixCommentVideoLinksPatch(ExtensionPatches.Boost, AppCompatibility.Boost) {
        hookBoostCommentVideoLinks()
    }

internal fun hookBoostCommentVideoLinks(): FieldReference {
        val getter = Fingerprint(
            parameters = emptyList(),
            returnType = "Ljava/lang/String;",
            strings = listOf("https://v.redd.it/", "/DASHPlaylist.mpd"),
        )
        val owner = getter.classDef
        val instructions = getter.method.implementation!!.instructions
        // R8 unmerged the video parser and erased its superclass constructor's String parameter.
        // The native fallback still reads the original URL and casts it from the parent's Object slot.
        val source = instructions.withIndex().mapNotNull { (index, instruction) ->
            val field = (instruction as? ReferenceInstruction)?.reference as? FieldReference
            val next = instructions.getOrNull(index + 1)
            if (instruction.opcode == Opcode.IGET_OBJECT && field != null && field.definingClass == owner.superclass &&
                field.type == "Ljava/lang/Object;" && next?.opcode == Opcode.CHECK_CAST &&
                ((next as? ReferenceInstruction)?.reference as? TypeReference)?.type == "Ljava/lang/String;"
            ) field else null
        }.distinct().single()
        getter.wrapMorpheHook(before = """
            iget-object v0, p0, $source
            check-cast v0, Ljava/lang/String;
            invoke-static {v0}, $COMMENT_VIDEO_LINKS->dashUrl(Ljava/lang/String;)Ljava/lang/String;
            move-result-object v0
            if-eqz v0, :morphe_native_video
            return-object v0
            :morphe_native_video
            nop
        """)
        return source
}

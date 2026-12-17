/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.patches.reddit.customclients.redditisfun.feed

import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.classDefForEach
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patches.reddit.customclients.AppCompatibility
import app.morphe.patches.reddit.customclients.redditisfun.bindings.RifNativeSku
import app.morphe.patches.reddit.customclients.redditisfun.bindings.resolveRifNativeSku
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction

private const val ROWS_AHEAD = 8

// RIF requests the next page only once the footer row is on screen, so every page ends with a wait.
// Request it while a few rows are still left.
internal val loadNextPageEarlyPatch = patch {
    compatibleWith(*AppCompatibility.RedditIsFun)

    execute {
        val free = resolveRifNativeSku(buildList { classDefForEach(::add) }) == RifNativeSku.FREE
        val scrolled = mutableClassDefBy(if (free) "Lb5/t0;" else "Lc5/t0;").methods.single {
            it.name == "b" && it.parameterTypes.map(CharSequence::toString) ==
                    listOf("Landroidx/recyclerview/widget/RecyclerView;", "I", "I")
        }
        // if (firstVisible + visibleCount >= itemCount)
        val sum = scrolled.implementation!!.instructions.withIndex().single {
            it.value.opcode == Opcode.ADD_INT_2ADDR || it.value.opcode == Opcode.ADD_INT
        }.index
        val compare = scrolled.getInstruction<TwoRegisterInstruction>(sum + 1)
        check(compare.opcode == Opcode.IF_LT) { "Unexpected RIF feed paging comparison: ${compare.opcode}" }
        scrolled.addInstruction(sum + 1, "add-int/lit8 v${compare.registerA}, v${compare.registerA}, $ROWS_AHEAD")
    }
}

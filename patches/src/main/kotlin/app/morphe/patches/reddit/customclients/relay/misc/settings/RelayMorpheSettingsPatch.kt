/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.patches.reddit.customclients.relay.misc.settings

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.getReference
import app.morphe.patches.all.misc.PatchCategory
import app.morphe.patches.reddit.customclients.AppCompatibility
import app.morphe.patches.reddit.customclients.ExtensionPatches
import app.morphe.patches.reddit.customclients.MORPHE_SETTINGS_DESCRIPTION
import app.morphe.patches.reddit.customclients.morpheSettingsContextPatch
import app.morphe.patches.reddit.customclients.morpheSettingsResourcesPatch
import app.morphe.patches.reddit.customclients.wrapMorpheHook
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val SETTINGS = "Lreddit/news/preferences/SettingsActivity;"
private const val ENTRY = "Lapp/morphe/extension/relay/settings/RelaySettingsEntry;"
private const val HEADER_ADAPTER_CONSTRUCTOR =
    "Lreddit/news/adapters/PreferenceHeaderAdapter;-><init>(Landroid/content/Context;Ljava/util/ArrayList;)V"
private const val INITIAL_SELECTION = "Landroid/widget/AbsListView;->setItemChecked(IZ)V"

@Suppress("unused")
val relayMorpheSettingsPatch = patch("Relay Morphe settings", MORPHE_SETTINGS_DESCRIPTION, default = true) {
    category(PatchCategory.INTERFACE)
    compatibleWith(*AppCompatibility.Relay)
    dependsOn(ExtensionPatches.Relay, morpheSettingsResourcesPatch, morpheSettingsContextPatch)

    execute {
        val create = Fingerprint(definingClass = SETTINGS, name = "onCreate",
            parameters = listOf("Landroid/os/Bundle;"), returnType = "V").method
        val instructions = checkNotNull(create.implementation).instructions
        val constructor = instructions.withIndex().single { (_, instruction) ->
            instruction.getReference<MethodReference>()?.toString() == HEADER_ADAPTER_CONSTRUCTOR
        }
        val adapter = constructor.value as FiveRegisterInstruction
        require(adapter.opcode == Opcode.INVOKE_DIRECT && adapter.registerCount == 3)
        val checked = instructions.withIndex().single { (_, instruction) ->
            instruction.getReference<MethodReference>()?.toString() == INITIAL_SELECTION
        }
        val selection = checked.value as FiveRegisterInstruction
        require(checked.index > constructor.index && selection.registerCount == 3 &&
                instructions[checked.index + 1].opcode == Opcode.RETURN_VOID)
        // The two-pane layout still starts with General selected, now at position one.
        create.addInstruction(checked.index, "const/4 v${selection.registerD}, 0x1")
        create.addInstruction(constructor.index,
            "invoke-static {v${adapter.registerD}, v${adapter.registerE}}, $ENTRY->prepend(Landroid/content/Context;Ljava/util/ArrayList;)V")

        Fingerprint(definingClass = SETTINGS,
            parameters = listOf("Landroid/widget/AdapterView;", "Landroid/view/View;", "I", "J"),
            returnType = "V", strings = listOf("FragmentType")).wrapMorpheHook(before = """
                invoke-static {p0, p1, p3}, $ENTRY->handleClick(Landroid/content/Context;Landroid/widget/AdapterView;I)Z
                move-result v0
                if-eqz v0, :morphe_skip_before
                return-void
            """)
    }
}

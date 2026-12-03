/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.patches.reddit.customclients.baconreader.api

import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.getReference
import app.morphe.patches.reddit.customclients.ExtensionPatches
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

private const val APACHE = "Lorg/apache/http/impl/client/DefaultHttpClient;"
private const val THROTTLED = "Lapp/morphe/extension/baconreader/http/ThrottledApacheClient;"

internal val apacheThrottlePatch = patch(default = false) {
    dependsOn(ExtensionPatches.BaconReader)
    execute {
        val rest = mutableClassDefBy("Lcom/onelouder/baconreader/connectivity/RestClient;")
        var clients = 0
        for (method in rest.methods) {
            val instructions = method.implementation?.instructions?.toList() ?: continue
            for ((index, instruction) in instructions.withIndex()) {
                if (instruction.opcode == Opcode.NEW_INSTANCE && instruction.getReference<TypeReference>()?.type == APACHE) {
                    val register = (instruction as OneRegisterInstruction).registerA
                    method.replaceInstruction(index, "new-instance v$register, $THROTTLED")
                } else if (instruction.opcode == Opcode.INVOKE_DIRECT) {
                    val constructor = instruction.getReference<MethodReference>() ?: continue
                    if (constructor.definingClass != APACHE || constructor.name != "<init>") continue
                    val call = instruction as FiveRegisterInstruction
                    check(call.registerCount == 3 && constructor.parameterTypes == listOf(
                        "Lorg/apache/http/conn/ClientConnectionManager;", "Lorg/apache/http/params/HttpParams;",
                    ))
                    method.replaceInstruction(index,
                        "invoke-direct {v${call.registerC}, v${call.registerD}, v${call.registerE}}, " +
                            "$THROTTLED-><init>(${constructor.parameterTypes.joinToString("")})V")
                    clients++
                }
            }
        }
        check(clients > 0) { "BaconReader's Reddit HTTP transport was not found" }
    }
}

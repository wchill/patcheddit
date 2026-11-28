/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.patches.reddit.customclients.sync.syncforreddit.fix.user

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod

private const val STRING = "Ljava/lang/String;"

private val userInfoRequest = Fingerprint(
    returnType = STRING,
    strings = listOf("/about.json"),
    custom = { _, classDef -> classDef.sourceFile == "OAuthUserInfoRequest.java" },
)

internal val isolateUserInfoCachePatch = patch(default = false) {
    execute {
        val request = userInfoRequest.classDef
        val superclass = checkNotNull(request.superclass)
        check(request.methods.none {
            it.name == "getCacheKey" && it.parameterTypes.isEmpty() && it.returnType == STRING
        }) { "Sync's user info request already overrides getCacheKey" }
        // Volley shares parsed responses for matching keys. The same URL also serves a Boolean
        // Gold check, so namespace this parser without changing the URL or disabling caching.
        request.methods.add(ImmutableMethod(
            request.type, "getCacheKey", emptyList(), STRING, AccessFlags.PUBLIC.value,
            null, null, MutableMethodImplementation(3),
        ).toMutable().apply {
            addInstructions(0, """
                invoke-super {p0}, $superclass->getCacheKey()$STRING
                move-result-object v0
                const-string v1, "patcheddit:sync:user-info:"
                invoke-virtual {v1, v0}, Ljava/lang/String;->concat($STRING)$STRING
                move-result-object v0
                return-object v0
            """)
        })
    }
}

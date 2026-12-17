/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.patches.reddit.customclients

import app.morphe.patcher.Patcher
import app.morphe.patcher.PatcherConfig
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class JoeyFeedFilterTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun findsTheNativeSubmissionLoopWithoutDependingOnItsObfuscatedName() {
        val path = System.getenv("JOEY_APK")
        assumeTrue("Set JOEY_APK to stock Joey 2.1.6.5", path != null)
        val inspect = patch(default = false) {
            execute {
                val owner = mutableClassDefBy("Lw8/j;")
                val original = owner.methods.single { it.name == "Z" }
                owner.methods.remove(original)
                owner.methods.add(ImmutableMethod(
                    owner.type, "renamedFeed", original.parameters, original.returnType,
                    original.accessFlags, original.annotations, original.hiddenApiRestrictions,
                    original.implementation,
                ).toMutable())
                assertEquals(1, joeySubmissionFeedFingerprint.matchAll().size)
                assertEquals("renamedFeed", joeySubmissionFeedFingerprint.method.name)
            }
        }
        Patcher(PatcherConfig(File(checkNotNull(path)), temporaryFolder.newFolder("joey"))).use { patcher ->
            patcher += setOf(inspect)
            runBlocking { patcher().collect { it.exception?.let { failure -> throw failure } } }
        }
    }
}

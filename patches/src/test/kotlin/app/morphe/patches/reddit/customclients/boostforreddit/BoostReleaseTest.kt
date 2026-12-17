/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.patches.reddit.customclients.boostforreddit

import app.morphe.patcher.Patcher
import app.morphe.patcher.PatcherConfig
import app.morphe.patcher.patch.patch
import app.morphe.patcher.resource.ResourceType.STRING
import app.morphe.patcher.resource.resourceId
import app.morphe.patches.reddit.customclients.AppCompatibility
import app.morphe.patches.reddit.customclients.boostModelFeedFilterPatch
import app.morphe.patches.reddit.customclients.boostforreddit.bindings.BoostApi
import app.morphe.patches.reddit.customclients.boostforreddit.bindings.BoostBindings
import app.morphe.patches.reddit.customclients.boostforreddit.fix.inlinemedia.suppressNativeInlinePreview
import app.morphe.patches.reddit.customclients.boostforreddit.fix.gallery.createProgressiveMediaSourceBridge
import app.morphe.patches.reddit.customclients.boostforreddit.fix.gallery.installGalleryHostLifecycleHooks
import app.morphe.patches.reddit.customclients.boostforreddit.fix.feed.installFilteredPageNativeHooks
import app.morphe.patches.reddit.customclients.boostforreddit.fix.feed.installFilteredPageManualActionHook
import app.morphe.patches.reddit.customclients.boostforreddit.misc.extension.exposeBoostNativeRecyclerView
import com.android.tools.smali.dexlib2.AccessFlags
import app.morphe.patches.reddit.customclients.boostforreddit.fix.video.hookBoostCommentVideoLinks
import app.morphe.patches.reddit.customclients.boostforreddit.fix.apilookups.hookHistoryPaging
import app.morphe.patcher.Fingerprint
import app.morphe.patches.reddit.customclients.boostforreddit.http.reddit.StateSubmissionViewSetStateFingerprint
import app.morphe.patches.reddit.customclients.boostforreddit.http.reddit.overrideRemovalReasonStrings
import app.morphe.patches.reddit.customclients.misc.extension.mapping.FieldId
import app.morphe.patches.reddit.customclients.misc.extension.mapping.MethodId
import app.morphe.patches.reddit.customclients.misc.extension.mapping.ProguardMapping
import com.android.tools.smali.dexlib2.DexFileFactory
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.WideLiteralInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.MessageDigest
import java.util.HexFormat
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BoostReleaseTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private fun mappingText() = checkNotNull(javaClass.classLoader.getResourceAsStream("boost/mapping.txt"))
        .bufferedReader().use { it.readText() }

    @Test
    fun compatibilityAndMappingTargetTheSameRelease() {
        val version = BoostBindings.table.version
        assertEquals("1.14.5", version)
        assertEquals(listOf(version), AppCompatibility.Boost.single().targets.map { it.version })
        assertTrue(mappingText().lineSequence().first().endsWith("Boost $version APK."))
        BoostBindings.table.mapping(ProguardMapping.read(mappingText().reader()).reversed())
    }

    @Test
    fun inlinePreviewHookPreservesTheNewNativeModePreference() {
        val path = System.getenv("BOOST_APK")
        assumeTrue("Set BOOST_APK to the official Boost ${BoostBindings.table.version} APK", path != null)
        val inspect = patch(default = false) {
            execute {
                suppressNativeInlinePreview()
                val holder = app.morphe.patcher.patch.classDefBy(BoostApi.CommentViewHolder.type)
                val method = holder.methods.single { method ->
                    method.implementation?.instructions?.any {
                        (it as? ReferenceInstruction)?.reference?.toString() ==
                            "Lapp/morphe/extension/boost/media/InlineMedia;->useNativePreview(Ljava/lang/String;)Ljava/lang/String;"
                    } == true
                }
                val references = method.implementation!!.instructions.mapNotNull {
                    (it as? ReferenceInstruction)?.reference?.toString()
                }
                assertTrue("pref_comments_inline_media_mode" in references)
                assertEquals(2, references.count {
                    it == "Landroid/content/SharedPreferences;->getString(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;"
                })
                assertTrue("wifi" in references && "never" in references)
            }
        }
        Patcher(PatcherConfig(File(checkNotNull(path)), temporaryFolder.newFolder("inline"))).use { patcher ->
            patcher += setOf(inspect)
            runBlocking { patcher().collect { it.exception?.let { failure -> throw failure } } }
        }
    }

    @Test
    fun galleryBridgeRetainsTheCustomHttpFactoryDespiteNativeTypeNarrowing() {
        val path = System.getenv("BOOST_APK")
        assumeTrue("Set BOOST_APK to the official Boost ${BoostBindings.table.version} APK", path != null)
        val inspect = patch(default = false) {
            execute {
                val original = BoostApi.ProgressiveMediaSourceFactory.createMediaSource.fingerprint().method
                val bridge = createProgressiveMediaSourceBridge()
                assertEquals(original.parameterTypes.map(CharSequence::toString) + BoostBindings.table.classes.getValue(
                    "Lcom/google/android/exoplayer2/upstream/DataSource\$Factory;",
                ), bridge.parameterTypes.map(CharSequence::toString))
                assertEquals(original.implementation!!.registerCount + 1, bridge.implementation!!.registerCount)
                val overridden = bridge.implementation!!.instructions.single { it.opcode == Opcode.MOVE_OBJECT_FROM16 }
                    as TwoRegisterInstruction
                assertEquals(original.implementation!!.registerCount, overridden.registerB)
                val field = original.implementation!!.instructions.single {
                    ((it as? ReferenceInstruction)?.reference as? FieldReference)?.type ==
                        BoostApi.DefaultDataSourceFactory.type
                } as TwoRegisterInstruction
                assertEquals(field.registerA, overridden.registerA)
                assertTrue(bridge.implementation!!.instructions.none {
                    ((it as? ReferenceInstruction)?.reference as? FieldReference)?.type ==
                        BoostApi.DefaultDataSourceFactory.type
                })
            }
        }
        Patcher(PatcherConfig(File(checkNotNull(path)), temporaryFolder.newFolder("gallery"))).use { patcher ->
            patcher += setOf(inspect)
            runBlocking { patcher().collect { it.exception?.let { failure -> throw failure } } }
        }
    }

    @Test
    fun galleryLifecycleReleasesOnNativeStopAndResumesAfterNativeSetup() {
        val path = System.getenv("BOOST_APK")
        assumeTrue("Set BOOST_APK to the official Boost ${BoostBindings.table.version} APK", path != null)
        val inspect = patch(default = false) {
            execute {
                installGalleryHostLifecycleHooks()
                val gallery = app.morphe.patcher.patch.classDefBy(BoostApi.GalleryActivity.type)
                fun calls(name: String) = gallery.methods.single { it.name == name }
                    .implementation!!.instructions.mapNotNull { (it as? ReferenceInstruction)?.reference?.toString() }
                assertEquals(listOf(
                    "Lapp/morphe/extension/boost/gallery/GalleryAnimatedPreview;->stopHost(Ljava/lang/Object;)V",
                    "${gallery.superclass}->onStop()V",
                ), calls("onStop"))
                val resume = calls("onResume")
                val original = resume.indexOfFirst { it.contains("->morpheOriginal_onResume_") }
                val restart = resume.indexOf("Lapp/morphe/extension/boost/gallery/GalleryAnimatedPreview;->resumeHost(Ljava/lang/Object;)V")
                assertTrue(original >= 0 && restart > original)
            }
        }
        Patcher(PatcherConfig(File(checkNotNull(path)), temporaryFolder.newFolder("gallery-lifecycle"))).use { patcher ->
            patcher += setOf(inspect)
            runBlocking { patcher().collect { it.exception?.let { failure -> throw failure } } }
        }
    }

    @Test
    fun filteredPagesCannotBypassTheUiBudgetThroughNativeViewportFill() {
        val path = System.getenv("BOOST_APK")
        assumeTrue("Set BOOST_APK to the official Boost ${BoostBindings.table.version} APK", path != null)
        val inspect = patch(default = false) {
            execute {
                installFilteredPageNativeHooks()
                val owner = app.morphe.patcher.patch.classDefBy(BoostApi.SubmissionRecyclerViewFragment.type)
                val bodies = owner.methods.filter { method ->
                    method.implementation?.instructions?.any {
                        (it as? ReferenceInstruction)?.reference?.toString()?.contains("->onNativePage(") == true
                    } == true
                }
                assertEquals(2, bodies.size)
                for (body in bodies) {
                    val calls = body.implementation!!.instructions.mapNotNull {
                        (it as? ReferenceInstruction)?.reference?.toString()
                    }
                    assertTrue(calls.any { it.contains("->postViewportFill(") })
                    assertTrue("Landroid/view/View;->post(Ljava/lang/Runnable;)Z" !in calls)
                }
                val snackbar = BoostApi.ThingFragment.filteredNextPageSnackbar.fingerprint().method
                installFilteredPageManualActionHook(snackbar)
                assertTrue(snackbar.implementation!!.instructions.any {
                    (it as? ReferenceInstruction)?.reference?.toString()?.contains("->manualAction(") == true
                })
            }
        }
        Patcher(PatcherConfig(File(checkNotNull(path)), temporaryFolder.newFolder("filtered-page"))).use { patcher ->
            patcher += setOf(inspect)
            runBlocking { patcher().collect { it.exception?.let { failure -> throw failure } } }
        }
    }

    @Test
    fun nativeRecyclerFieldIsExposedWithoutChangingItsSignatureOrOtherFlags() {
        val path = System.getenv("BOOST_APK")
        assumeTrue("Set BOOST_APK to the official Boost ${BoostBindings.table.version} APK", path != null)
        val inspect = patch(default = false) {
            execute {
                val binding = BoostApi.SubmissionRecyclerViewFragment.mRecyclerView
                val before = app.morphe.patcher.patch.classDefBy(binding.type).fields.single(binding::matches).accessFlags
                exposeBoostNativeRecyclerView()
                val field = app.morphe.patcher.patch.classDefBy(binding.type).fields.single(binding::matches)
                assertTrue(AccessFlags.PUBLIC.isSet(field.accessFlags))
                assertEquals(before and (AccessFlags.PUBLIC.value or AccessFlags.PRIVATE.value or AccessFlags.PROTECTED.value).inv(),
                    field.accessFlags and AccessFlags.PUBLIC.value.inv())
            }
        }
        Patcher(PatcherConfig(File(checkNotNull(path)), temporaryFolder.newFolder("native-access"))).use { patcher ->
            patcher += setOf(inspect)
            runBlocking { patcher().collect { it.exception?.let { failure -> throw failure } } }
        }
    }
    @Test
    fun feedFilteringUsesTheNewThingFragmentAndMappedCommentState() {
        val path = System.getenv("BOOST_APK")
        assumeTrue("Set BOOST_APK to the official Boost ${BoostBindings.table.version} APK", path != null)
        val inspect = patch(default = false) {
            dependsOn(boostModelFeedFilterPatch)
            execute {
                val comments = app.morphe.patcher.patch.classDefBy(BoostApi.CommentViewModel.type)
                val depth = comments.methods.single { it.name == "patchedditCommentDepth" }
                assertTrue(BoostApi.CommentViewModel.depth.matches(
                    (depth.implementation!!.instructions.first() as ReferenceInstruction).reference as FieldReference,
                ))
            }
        }
        Patcher(PatcherConfig(File(checkNotNull(path)), temporaryFolder.newFolder("filter"))).use { patcher ->
            patcher += setOf(inspect)
            runBlocking { patcher().collect { it.exception?.let { failure -> throw failure } } }
        }
    }

    @Test
    fun commentVideoHookReadsTheUnmergedParsersOriginalUrl() {
        val path = System.getenv("BOOST_APK")
        assumeTrue("Set BOOST_APK to the official Boost ${BoostBindings.table.version} APK", path != null)
        val inspect = patch(default = false) {
            execute {
                val source = hookBoostCommentVideoLinks()
                assertEquals("Ljava/lang/Object;", source.type)
                assertTrue(app.morphe.patcher.patch.classDefBy(source.definingClass).fields.any {
                    it.name == source.name && it.type == source.type
                })
            }
        }
        Patcher(PatcherConfig(File(checkNotNull(path)), temporaryFolder.newFolder("video"))).use { patcher ->
            patcher += setOf(inspect)
            runBlocking { patcher().collect { it.exception?.let { failure -> throw failure } } }
        }
    }

    @Test
    fun historyPagingReadsTheActualTaskCaptureAndPreservesSerialDispatch() {
        val path = System.getenv("BOOST_APK")
        assumeTrue("Set BOOST_APK to the official Boost ${BoostBindings.table.version} APK", path != null)
        val inspect = patch(default = false) {
            execute {
                val captured = hookHistoryPaging()
                assertTrue(app.morphe.patcher.patch.classDefBy(captured.definingClass).fields.any {
                    it.name == captured.name && it.type == captured.type
                })
                val dispatch = Fingerprint(
                    returnType = "V", parameters = listOf("Lnet/dean/jraw/paginators/Paginator;", "Z"),
                    strings = listOf("paginator_limit"),
                ).method.implementation!!.instructions
                assertTrue(dispatch.any {
                    it.opcode == Opcode.IGET_OBJECT &&
                        (it as? ReferenceInstruction)?.reference?.toString() == captured.toString()
                })
                val calls = dispatch.mapNotNull { (it as? ReferenceInstruction)?.reference?.toString() }
                assertTrue("Landroid/os/AsyncTask;->execute([Ljava/lang/Object;)Landroid/os/AsyncTask;" in calls)
                assertTrue("Landroid/os/AsyncTask;->executeOnExecutor(Ljava/util/concurrent/Executor;[Ljava/lang/Object;)Landroid/os/AsyncTask;" in calls)
                assertTrue("Lnet/dean/jraw/paginators/SpecificPaginator;" in calls)
            }
        }
        Patcher(PatcherConfig(File(checkNotNull(path)), temporaryFolder.newFolder("history"))).use { patcher ->
            patcher += setOf(inspect)
            runBlocking { patcher().collect { it.exception?.let { failure -> throw failure } } }
        }
    }

    @Test
    fun undeleteUsesTheTargetApksRemovalReasonStrings() {
        val path = System.getenv("BOOST_APK")
        assumeTrue("Set BOOST_APK to the official Boost ${BoostBindings.table.version} APK", path != null)
        val inspect = patch(default = false) {
            execute {
                val method = StateSubmissionViewSetStateFingerprint.method
                method.overrideRemovalReasonStrings()
                val removalOverride = method.implementation!!.instructions.takeWhile { it.opcode != Opcode.RETURN_VOID }
                assertEquals(listOf("copyright_takedown", "content_takedown"), removalOverride.mapNotNull {
                    ((it as? ReferenceInstruction)?.reference as? StringReference)?.string
                })
                val expected = listOf(
                    "removed_by_copyright_takedown_header", "removed_by_copyright_takedown_summary",
                    "removed_by_anti_evil_ops_header", "removed_by_anti_evil_ops_summary",
                ).map { resourceId(STRING, it) }
                assertEquals(expected, removalOverride.filter { it.opcode == Opcode.CONST }.map {
                    (it as WideLiteralInstruction).wideLiteral
                })
            }
        }
        Patcher(PatcherConfig(File(checkNotNull(path)), temporaryFolder.newFolder("patch"))).use { patcher ->
            patcher += setOf(inspect)
            runBlocking { patcher().collect { it.exception?.let { failure -> throw failure } } }
        }
    }

    @Test
    fun allMappingsAndBindingsResolveAgainstOfficialApk() {
        val path = System.getenv("BOOST_APK")
        assumeTrue("Set BOOST_APK to the official Boost ${BoostBindings.table.version} APK", path != null)
        val apk = File(checkNotNull(path))
        val text = mappingText()
        val checksum = text.lineSequence().single { it.startsWith("# APK SHA-256: ") }.substringAfter(": ")
        assertEquals(checksum, HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(apk.readBytes())))

        val container = DexFileFactory.loadDexContainer(apk, null)
        val native = container.dexEntryNames.flatMap { checkNotNull(container.getEntry(it)).dexFile.classes }
        val classes = native.mapTo(HashSet()) { it.type }
        val methods = native.flatMap { cls ->
            cls.methods.map { MethodId(it.definingClass, it.name, it.parameterTypes.map(CharSequence::toString), it.returnType) }
        }.toSet()
        val fields = native.flatMap { cls ->
            cls.fields.map { FieldId(it.definingClass, it.name, it.type) }
        }.toSet()
        val libraries = ProguardMapping.read(text.reader())
        assertEquals(emptySet(), libraries.classes.keys - classes, "Missing library classes")
        assertEquals(emptySet(), libraries.methods.keys - methods, "Missing library methods")
        assertEquals(emptySet(), libraries.fields.keys - fields, "Missing library fields")
        BoostBindings.table.sourceDefinitions(native, libraries.reversed())

        val widgetMethod = native.asSequence().flatMap { it.methods.asSequence() }
            .single { BoostApi.UpdateImageWidget.imageWidgetProviderUpdateWithSubmission.matches(it) }
        val instructions = checkNotNull(widgetMethod.implementation).instructions.toList()
        val pendingIntentCall = instructions.withIndex().single { (_, instruction) ->
            (instruction as? ReferenceInstruction)?.reference?.toString() ==
                "Landroid/app/PendingIntent;->getActivity(Landroid/content/Context;ILandroid/content/Intent;I)Landroid/app/PendingIntent;"
        }
        val flagOr = instructions[pendingIntentCall.index - 1]
        val flagConstant = instructions[pendingIntentCall.index - 2]
        assertEquals(Opcode.OR_INT_2ADDR, flagOr.opcode)
        assertEquals(0x08000000L, (flagConstant as WideLiteralInstruction).wideLiteral)
        assertEquals((flagConstant as OneRegisterInstruction).registerA, (flagOr as TwoRegisterInstruction).registerB)
        assertEquals((pendingIntentCall.value as FiveRegisterInstruction).registerF, flagOr.registerA)

        val redgifsHelper = native.single { it.type == BoostApi.Utils.type }
        val redgifsInitializer = redgifsHelper.methods.single { it.name == "<clinit>" }
        assertTrue(checkNotNull(redgifsInitializer.implementation).instructions.any {
            ((it as? ReferenceInstruction)?.reference as? StringReference)?.string == "[?&]boost_expires=(\\d+)"
        })
        val redgifsReader = redgifsHelper.methods.single {
            it.name == "w" && it.parameterTypes.singleOrNull() == "Lcom/rubenmayayo/reddit/models/reddit/SubmissionModel;"
        }
        val strippingCalls = listOf(
            "Ljava/util/regex/Matcher;->start()I",
            "Ljava/lang/String;->substring(II)Ljava/lang/String;",
            "Ljava/util/regex/Matcher;->end()I",
            "Ljava/lang/String;->substring(I)Ljava/lang/String;",
            "Ljava/lang/String;->concat(Ljava/lang/String;)Ljava/lang/String;",
        )
        assertEquals(strippingCalls, checkNotNull(redgifsReader.implementation).instructions
            .mapNotNull { (it as? ReferenceInstruction)?.reference?.toString() }
            .filter { it in strippingCalls })

        val avatarClass = native.single { it.type == BoostApi.ProfileAvatarDrawable.type }
        val avatarConstructor = avatarClass.methods.single { BoostApi.ProfileAvatarDrawable.construct.matches(it) }
        val avatarDraw = avatarClass.methods.single { it.name == "draw" && it.parameterTypes.singleOrNull() == "Landroid/graphics/Canvas;" }
        fun referencesAvatarBitmap(instruction: com.android.tools.smali.dexlib2.iface.instruction.Instruction) =
            ((instruction as? ReferenceInstruction)?.reference as? FieldReference)
                ?.let(BoostApi.ProfileAvatarDrawable.bitmap::matches) == true
        assertTrue(checkNotNull(avatarConstructor.implementation).instructions.any {
            it.opcode == Opcode.IPUT_OBJECT && referencesAvatarBitmap(it)
        })
        assertTrue(checkNotNull(avatarDraw.implementation).instructions.any {
            it.opcode == Opcode.IGET_OBJECT && referencesAvatarBitmap(it)
        })
        assertTrue(checkNotNull(avatarDraw.implementation).instructions.any {
            (it as? ReferenceInstruction)?.reference?.toString() ==
                "Landroid/graphics/Canvas;->drawBitmap(Landroid/graphics/Bitmap;Landroid/graphics/Rect;Landroid/graphics/Rect;Landroid/graphics/Paint;)V"
        })

        val avatarSetter = native.asSequence().flatMap { it.methods.asSequence() }
            .single { BoostApi.DrawerActivity.setProfileAvatar.matches(it) }
        val avatarSetterReferences = checkNotNull(avatarSetter.implementation).instructions
            .mapNotNull { (it as? ReferenceInstruction)?.reference?.toString() }.toSet()
        assertTrue("Landroid/view/MenuItem;->setIcon(Landroid/graphics/drawable/Drawable;)Landroid/view/MenuItem;" in avatarSetterReferences)
        assertTrue("Landroid/view/MenuItem;->setIcon(I)Landroid/view/MenuItem;" in avatarSetterReferences)
    }
}

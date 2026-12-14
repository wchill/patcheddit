/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.patches.reddit.customclients.boostforreddit.misc.extension

import app.morphe.patches.reddit.customclients.boostforreddit.bindings.BoostApi

import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.classDefForEach
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patches.all.misc.extension.SHARED_UTILS_EXTENSION_CLASS
import app.morphe.patches.all.misc.extension.activityOnCreateExtensionHook
import app.morphe.patches.reddit.customclients.boostforreddit.misc.extension.mapping.verifyBoostLibraryReferences
import app.morphe.patches.reddit.customclients.http.installOkHttpInterceptors
import app.morphe.patches.reddit.customclients.misc.extension.cacheLibraryResourcesPatch
import app.morphe.patches.reddit.customclients.misc.extension.setExtensionReleaseVersion
import com.android.tools.smali.dexlib2.AccessFlags

internal fun exposeBoostNativeRecyclerView() {
    val binding = BoostApi.SubmissionRecyclerViewFragment.mRecyclerView
    val field = mutableClassDefBy(binding.type).fields.single(binding::matches)
    // The extension payload is retained even when its optional pagination hook is deselected.
    field.accessFlags = (field.accessFlags and (AccessFlags.PRIVATE.value or AccessFlags.PROTECTED.value).inv()) or
        AccessFlags.PUBLIC.value
}

internal val boostExtensionPatch = patch {
    dependsOn(boostNativeLibrariesPatch, cacheLibraryResourcesPatch)
    extendWith {
        val input = checkNotNull(object {}.javaClass.classLoader.getResourceAsStream("extensions/boost.mpe")) {
            "Boost extension payload was not found"
        }
        prepareBoostExtension(input)
    }

    execute {
        exposeBoostNativeRecyclerView()
        classDefBy(SHARED_UTILS_EXTENSION_CLASS)
        installOkHttpInterceptors("boost", "Lokhttp3/OkHttpClient;")
    }

    finalize {
        activityOnCreateExtensionHook(BoostApi.MyApplication.type)(SHARED_UTILS_EXTENSION_CLASS)
        setExtensionReleaseVersion()
        val classes = buildList { classDefForEach(::add) }
        val nativeTypes = BoostNativeLibraries.classes.mapTo(HashSet()) { it.type }
        val extensionTypes = classes.filter { it.type !in nativeTypes }.mapTo(HashSet()) { it.type }
        verifyBoostLibraryReferences(classes, extensionTypes, BoostNativeLibraries.instructionReferences)
    }
}

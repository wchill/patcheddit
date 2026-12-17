/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.patches.reddit.customclients.boostforreddit.misc.extension

import app.morphe.patcher.patch.classDefForEach
import app.morphe.patcher.patch.patch
import app.morphe.patches.reddit.customclients.boostforreddit.bindings.BoostBindings
import app.morphe.patches.reddit.customclients.boostforreddit.misc.extension.mapping.boostInstructionReferences
import app.morphe.patches.reddit.customclients.misc.extension.privateCacheLibraryType
import app.morphe.patches.reddit.customclients.misc.extension.mapping.DexMappingRewriter
import app.morphe.patches.reddit.customclients.misc.extension.mapping.ProguardMapping

import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.writer.io.MemoryDataStore
import com.android.tools.smali.dexlib2.writer.pool.DexPool
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.logging.Logger

private const val PRIVATE_LIBRARY_PACKAGE = "app.morphe.extension.boost.libraries"
private val privateLibraryTypePrefix = "L${PRIVATE_LIBRARY_PACKAGE.replace('.', '/')}/"
internal object BoostNativeLibraries {
    var classes: List<ClassDef> = emptyList()
    var instructionReferences: Set<Pair<Opcode, String>> = emptySet()

    val mapping: ProguardMapping by lazy {
        val input = checkNotNull(javaClass.classLoader.getResourceAsStream("boost/mapping.txt")) {
            "Bundled Boost mapping.txt was not found"
        }
        input.reader().use(ProguardMapping::read)
    }
}

internal val boostNativeLibrariesPatch = patch(default = false) {
    execute {
        BoostNativeLibraries.classes = buildList { classDefForEach(::add) }
        BoostNativeLibraries.instructionReferences = boostInstructionReferences(BoostNativeLibraries.classes)
    }
}

internal fun prepareBoostExtension(input: InputStream): InputStream {
    val dex = input.use { DexBackedDexFile.fromInputStream(null, it.buffered()) }
    val sourceDefinitions = dex.classes.toList()
    // Keep callback interfaces and singleton values compatible with calls into Boost.
    val sharedKotlinTypes = setOf(
        "Lkotlin/Function;", "Lkotlin/Unit;", "Lkotlin/jvm/internal/DefaultConstructorMarker;",
    )
    val privateNames = sourceDefinitions.mapNotNull { cls ->
        val type = cls.type
        val target = if (type.startsWith("Lkotlin/") && type !in sharedKotlinTypes &&
            !type.startsWith("Lkotlin/jvm/functions/")
        ) {
            privateLibraryTypePrefix + type.removePrefix("L")
        } else {
            privateCacheLibraryType(type)
        }
        if (type == target) null else type to target
    }.toMap()
    val isolation = DexMappingRewriter(
        ProguardMapping.classNames(privateNames), sourceDefinitions, resolveReflectiveFields = false,
    )
    val definitions = isolation.rewrite(sourceDefinitions)
    val libraries = BoostNativeLibraries.mapping
        .withNestedClasses(BoostNativeLibraries.classes.map { it.type })
        .reversed()
    val mapping = BoostBindings.table.mapping(libraries)
        .withNestedClasses(definitions.map { it.type })
    val adapterDefinitions = BoostBindings.table.sourceDefinitions(BoostNativeLibraries.classes, libraries)
    val nativeTypes = BoostNativeLibraries.classes.mapTo(HashSet()) { it.type }
    check(nativeTypes.isNotEmpty()) { "Boost extension loaded before native library preparation" }
    val kept = definitions.filterNot { mapping.type(it.type) in nativeTypes }
    val rewriter = DexMappingRewriter(mapping, adapterDefinitions + definitions)
    val rewritten = rewriter.rewrite(kept)
    val pool = DexPool(dex.opcodes)
    rewritten.forEach(pool::internClass)
    val output = MemoryDataStore()
    pool.writeTo(output)
    Logger.getLogger("BoostExtensionLibraries").info(
        "Using ${definitions.size - kept.size} app-provided library classes; " +
            "binding ${rewritten.size} extension classes to Boost's native API",
    )
    return ByteArrayInputStream(output.data)
}

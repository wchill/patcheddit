/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.patches.reddit.customclients.redditisfun.media

import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference

internal const val THREAD = "Lcom/andrewshu/android/reddit/things/objects/ThreadThing;"
private const val MEDIA = "Lcom/andrewshu/android/reddit/things/objects/ThreadMedia;"
private const val VIDEO = "Lcom/andrewshu/android/reddit/things/objects/ThreadMediaRedditVideo;"
private const val LIST = "Ljava/util/ArrayList;"

internal class RedditVideoTargets(
    /** ThreadThing's method that caches the post's own video when the post is opened. */
    val remember: Method,
    /** The video cache's instance getter and store method, and the ThreadThing getter for its key. */
    val cacheInstance: String,
    val cacheStore: String,
    val cacheKey: String,
    val dashUrl: String,
    private val media: String,
    private val video: String,
    private val parents: String,
) {
    /**
     * Puts the Reddit video of the post in [thing] into v0, falling back to the post it crossposts,
     * and jumps to [missing] when there is none or to [own] when it is the post's own. Uses v1.
     */
    fun videoOf(thing: String, missing: String, label: String, own: String = "${label}_found") = """
        invoke-virtual {$thing}, $media
        move-result-object v0
        if-eqz v0, :${label}_parent
        invoke-virtual {v0}, $video
        move-result-object v0
        if-nez v0, :$own
        :${label}_parent
        invoke-virtual {$thing}, $parents
        move-result-object v0
        if-eqz v0, :$missing
        invoke-virtual {v0}, $LIST->isEmpty()Z
        move-result v1
        if-nez v1, :$missing
        const/4 v1, 0x0
        invoke-virtual {v0, v1}, $LIST->get(I)Ljava/lang/Object;
        move-result-object v0
        instance-of v1, v0, $THREAD
        if-eqz v1, :$missing
        check-cast v0, $THREAD
        invoke-virtual {v0}, $media
        move-result-object v0
        if-eqz v0, :$missing
        invoke-virtual {v0}, $video
        move-result-object v0
        if-eqz v0, :$missing
        :${label}_found
    """
}

internal fun resolveRedditVideoTargets(definitions: List<ClassDef>): RedditVideoTargets {
    val error = "Unsupported RIF 5.6.22 native Reddit video integration."
    val classes = definitions.associateBy { it.type }
    fun Method.references() = (implementation?.instructions ?: emptyList()).mapNotNull {
        (it as? ReferenceInstruction)?.reference?.toString()
    }
    // The getter LoganSquare's generated serializer reads for a JSON key.
    fun jsonGetter(owner: String, key: String, returns: String): String {
        val code = classes["${owner.dropLast(1)}\$\$JsonObjectMapper;"]?.methods?.singleOrNull {
            it.name == "serialize" && it.parameterTypes.firstOrNull() == owner
        }?.implementation?.instructions?.toList() ?: error(error)
        val at = code.indices.singleOrNull {
            ((code[it] as? ReferenceInstruction)?.reference as? StringReference)?.string == key
        } ?: error(error)
        return (at - 1 downTo maxOf(at - 6, 0)).plus(at + 1..minOf(at + 6, code.lastIndex)).firstNotNullOfOrNull {
            ((code[it] as? ReferenceInstruction)?.reference as? MethodReference)?.takeIf { getter ->
                getter.definingClass == owner && getter.parameterTypes.isEmpty() && getter.returnType == returns
            }?.toString()
        } ?: error(error)
    }
    val store = "(Ljava/lang/String;$VIDEO)V"
    val candidates = classes[THREAD]?.methods?.filter { method ->
        method.returnType == "V" && method.parameterTypes.isEmpty() && method.references().any { it.endsWith(store) }
    } ?: error(error)
    // Once the method is hooked, the native code lives in its private copy.
    val native = candidates.singleOrNull { it.name.startsWith("morpheOriginal") }
    val remember = candidates.singleOrNull { it !== native } ?: error(error)
    val references = (native ?: remember).references()
    val cacheStore = references.first { it.endsWith(store) }
    val cache = cacheStore.substringBefore("->")
    return RedditVideoTargets(
        remember = remember,
        cacheInstance = references.firstOrNull { it.startsWith("$cache->") && it.endsWith("()$cache") } ?: error(error),
        cacheStore = cacheStore,
        // The cache key getter is used on both native paths; the link URL getter only on one.
        cacheKey = references.filter { it.startsWith("$THREAD->") && it.endsWith("()Ljava/lang/String;") }
            .groupingBy { it }.eachCount().entries.singleOrNull { it.value == 2 }?.key ?: error(error),
        dashUrl = jsonGetter(VIDEO, "dash_url", "Ljava/lang/String;"),
        media = references.firstOrNull { it.startsWith("$THREAD->") && it.endsWith("()$MEDIA") } ?: error(error),
        video = references.firstOrNull { it.startsWith("$MEDIA->") && it.endsWith("()$VIDEO") } ?: error(error),
        parents = jsonGetter(THREAD, "crosspost_parent_list", LIST),
    )
}

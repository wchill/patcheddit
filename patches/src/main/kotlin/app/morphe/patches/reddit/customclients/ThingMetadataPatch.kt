/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.patches.reddit.customclients

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.getReference
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patcher.util.proxy.mutableTypes.MutableField.Companion.toMutable
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import app.morphe.patches.reddit.customclients.boostforreddit.bindings.BoostApi
import app.morphe.util.addInstructionsAtControlFlowLabel
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import com.android.tools.smali.dexlib2.immutable.ImmutableField
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

internal const val THING_METADATA_GETTER = "getPatchedditMetadata()Ljava/util/Map;"
private const val KEY = "patchedditMetadata"
private const val CODEC = "Lapp/morphe/extension/shared/requests/ThingMetadata;"
private const val CARRIER = "Lapp/morphe/extension/shared/requests/ThingMetadataCarrier;"
private const val OBJECT = "Ljava/lang/Object;"
private const val STRING = "Ljava/lang/String;"
private const val MAP = "Ljava/util/Map;"
private const val JSON = "Lorg/json/JSONObject;"
private const val NODE = "Lcom/fasterxml/jackson/databind/JsonNode;"
private const val PARCEL = "Landroid/os/Parcel;"
private const val CURSOR = "Landroid/database/Cursor;"
private const val VALUES = "Landroid/content/ContentValues;"
private const val DATABASE = "Landroid/database/sqlite/SQLiteDatabase;"
private const val SQLITE_HELPER = "Landroid/database/sqlite/SQLiteOpenHelper;"
private const val LOGAN_MAPPER = "Lcom/bluelinelabs/logansquare/JsonMapper;"
private const val LOGAN = "Lcom/bluelinelabs/logansquare/LoganSquare;"

internal enum class ThingMetadataClient { BACON_READER, BOOST, INFINITY, JOEY, RIF, RELAY, SYNC }

internal fun Patch.withThingMetadata(client: ThingMetadataClient) = patch(default = false) {
    val filtering = when (client) {
        ThingMetadataClient.BACON_READER -> baconModelFeedFilterPatch
        ThingMetadataClient.BOOST -> boostModelFeedFilterPatch
        ThingMetadataClient.INFINITY -> infinityModelFeedFilterPatch
        ThingMetadataClient.JOEY -> joeyModelFeedFilterPatch
        ThingMetadataClient.RELAY -> relayModelFeedFilterPatch
        ThingMetadataClient.RIF -> rifModelFeedFilterPatch
        ThingMetadataClient.SYNC -> syncModelFeedFilterPatch
    }
    dependsOn(this@withThingMetadata, filtering)
    execute {
        fun dataFactory(method: Method) {
            wrapMorpheHook(mutableClassDefBy(method.definingClass), method, after = """
                invoke-static {v0, p0}, $CODEC->readThing($OBJECT$JSON)V
            """.trimIndent())
        }

        fun parcelMetadata(model: MutableClass) {
            val write = model.methods.single { it.matches("writeToParcel", listOf(PARCEL, "I"), "V") }
            wrapMorpheHook(model, write, after = """
                invoke-static {p0, p1}, $CODEC->writeParcel($CARRIER$PARCEL)V
            """.trimIndent())
            // Read after the stock Creator finishes, even when R8 has inlined the Parcel constructor.
            val creatorField = model.fields.single { it.name == "CREATOR" }
            val initializer = model.methods.single { it.name == "<clinit>" }.implementation!!.instructions
            val slot = initializer.indexOfFirst { it.getReference<FieldReference>()?.toString() == creatorField.toString() }
            check(slot >= 0)
            val creator = initializer.take(slot).last { it.opcode == Opcode.NEW_INSTANCE }.getReference<TypeReference>()!!.type
            val owner = mutableClassDefBy(creator)
            val read = owner.methods.single { it.matches("createFromParcel", listOf(PARCEL), OBJECT) }
            wrapMorpheHook(owner, read, after = """
                instance-of v1, v0, ${model.type}
                if-eqz v1, :morphe_other_parcel
                check-cast v0, $CARRIER
                invoke-static {v0, p1}, $CODEC->readParcel($CARRIER$PARCEL)V
                :morphe_other_parcel
            """.trimIndent())
        }

        fun ensureCacheColumn(helper: MutableClass, table: String) {
            check(helper.superclass == SQLITE_HELPER)
            val callback = helper.methods.singleOrNull { it.matches("onOpen", listOf(DATABASE), "V") }
            val migrate = """
                const-string v0, "$table"
                invoke-static {p1, v0}, $CODEC->ensureCacheColumn($DATABASE$STRING)V
            """.trimIndent()
            if (callback != null) {
                wrapMorpheHook(helper, callback, after = migrate)
            } else {
                helper.methods.add(newMethod(helper.type, "onOpen", listOf(DATABASE), "V", 3, """
                    invoke-super {p0, p1}, $SQLITE_HELPER->onOpen($DATABASE)V
                    $migrate
                    return-void
                """.trimIndent()))
            }
        }

        when (client) {
            ThingMetadataClient.BACON_READER -> {
                val prefix = "Lcom/onelouder/baconreader/"
                val base = "${prefix}reddit/ThingData;"
                val post = "${prefix}reddit/Link;"
                mutableClassDefBy(base).addMetadataMap(nativeJson = true)
                parcelMetadata(mutableClassDefBy(post))
                parcelMetadata(mutableClassDefBy("${prefix}reddit/Comment;"))
                val cache = mutableClassDefBy("${prefix}data/DBManager;")
                wrapMorpheHook(cache, cache.methods.single { it.matches("getLink", listOf(CURSOR), post) }, after = """
                    if-eqz v0, :morphe_no_metadata
                    invoke-static {v0, p0}, $CODEC->readCursor($CARRIER$CURSOR)V
                    :morphe_no_metadata
                """.trimIndent())
                wrapMorpheHook(cache, cache.methods.single { it.matches("valueLink", listOf("J", post), VALUES) }, after = """
                    invoke-static {p2, v0}, $CODEC->writeValues($CARRIER$VALUES)V
                """.trimIndent())
                ensureCacheColumn(mutableClassDefBy("${prefix}data/DB\$MyDbOpenHelper;"), "links")
            }
            ThingMetadataClient.BOOST -> {
                mutableClassDefBy(BoostApi.ContributionModel.type).addMetadataMap()
                // Boost's common Parcel constructor has additional native parameters.
                BoostApi.ContributionModel.construct.fingerprint().method.addMetadataBeforeReturns("readParcel")
                BoostApi.ContributionModel.writeToParcel.fingerprint().method.addMetadataBeforeReturns("writeParcel")
                for (factory in listOf(BoostApi.SubmissionModel.fromSubmission, BoostApi.CommentModel.commentModelDeserialize)) {
                    wrapMorpheHook(mutableClassDefBy(factory.type), factory.fingerprint().method, after = """
                        if-eqz v0, :morphe_no_metadata
                        invoke-virtual {p0}, ${BoostApi.JsonModel.type}->getDataNode()$NODE
                        move-result-object v1
                        ${readJackson("v0", "v1", "v2")}
                        :morphe_no_metadata
                    """.trimIndent())
                }
            }
            ThingMetadataClient.JOEY -> {
                val thing = mutableClassDefBy("Lnet/dean/jraw/models/Thing;")
                thing.addMetadataMap()
                val constructor = thing.methods.single { it.matches("<init>", listOf(NODE), "V") }
                // The native Thing constructor has no locals. Use a private static adapter for conversion.
                val bridge = "morpheReadThingMetadata"
                thing.methods.add(newMethod(thing.type, bridge, listOf(thing.type, NODE), "V", 3, """
                    ${readJackson("p0", "p1", "v0")}
                    return-void
                """.trimIndent(), AccessFlags.PRIVATE.value or AccessFlags.STATIC.value))
                constructor.atReturns(Opcode.RETURN_VOID, """
                    invoke-static/range {p0 .. p1}, ${thing.type}->$bridge(${thing.type}$NODE)V
                """.trimIndent())
            }
            ThingMetadataClient.RELAY -> {
                // Gson serializes and deserializes this field on both links and comments.
                mutableClassDefBy("Lreddit/news/oauth/reddit/model/base/RedditThing;").addMetadataMap(nativeJson = true)
                parcelMetadata(mutableClassDefBy("Lreddit/news/oauth/reddit/model/links/RedditLink;"))
                parcelMetadata(mutableClassDefBy("Lreddit/news/oauth/reddit/model/RedditComment;"))
            }
            ThingMetadataClient.RIF -> {
                for (name in listOf("ThreadThing", "CommentThing")) {
                    val model = mutableClassDefBy("Lcom/andrewshu/android/reddit/things/objects/$name;")
                    model.addMetadataMap()
                    parcelMetadata(model)
                    mutableClassDefBy("${model.type.dropLast(1)}\$\$JsonObjectMapper;").addLoganMetadata(model.type)
                }
            }
            ThingMetadataClient.INFINITY -> {
                for ((field, parameters) in listOf("num_comments" to listOf(JSON), "score_hidden" to listOf(JSON, "I"))) {
                    val factory = Fingerprint(
                        parameters = parameters,
                        strings = listOf("author_flair_text", field),
                        custom = { method, _ -> AccessFlags.STATIC.isSet(method.accessFlags) && method.returnType.startsWith("L") },
                    ).method
                    val model = mutableClassDefBy(factory.returnType)
                    model.addMetadataMap()
                    dataFactory(factory)
                    parcelMetadata(model)
                }
            }
            ThingMetadataClient.SYNC -> {
                val parse = syncThingParserFingerprint.matchAll(1..1).single().method
                val row = parse.implementation!!.instructions.withIndex().single { (_, instruction) ->
                    instruction.getReference<MethodReference>()?.toString() ==
                        "Ljava/util/ArrayList;->add($OBJECT)Z" &&
                        (instruction as? FiveRegisterInstruction)?.registerD == 5
                }.index
                parse.addInstructionsAtControlFlowLabel(row, "invoke-static {v2, v5}, $CODEC->writeThing($JSON$VALUES)V")
                val writer = Fingerprint(
                    returnType = VALUES, parameters = emptyList(),
                    strings = listOf("childCount", "comment_filtered"),
                ).matchAll(1..1).single().method
                val concrete = mutableClassDefBy(writer.definingClass)
                val reader = Fingerprint(
                    returnType = concrete.type, parameters = listOf(CURSOR),
                    strings = listOf("childCount", "comment_filtered"),
                ).matchAll(1..1).single().method
                val cursor = mutableClassDefBy(reader.definingClass)
                check(concrete.superclass == cursor.type)
                val model = classDefBy(checkNotNull(cursor.superclass))
                mutableClassDefBy(checkNotNull(model.superclass)).addMetadataMap()
                wrapMorpheHook(concrete, writer, after = """
                    invoke-static {p0, v0}, $CODEC->writeValues($CARRIER$VALUES)V
                """.trimIndent())
                wrapMorpheHook(cursor, reader, after = """
                    if-eqz v0, :morphe_no_metadata
                    invoke-static {v0, p0}, $CODEC->readCursor($CARRIER$CURSOR)V
                    :morphe_no_metadata
                """.trimIndent())
                val init = Fingerprint(
                    name = "<clinit>", strings = listOf("childCount", "comment_filtered"),
                    custom = { _, owner -> owner.superclass == SQLITE_HELPER },
                ).matchAll(1..1).single().method
                val helper = mutableClassDefBy(init.definingClass)
                ensureCacheColumn(helper, "tbl_posts")
                val assignment = init.implementation!!.instructions.withIndex().single { (_, instruction) ->
                    instruction.opcode == Opcode.SPUT_OBJECT && instruction.getReference<FieldReference>()?.let {
                        it.definingClass == helper.type && it.type == "[Ljava/lang/String;"
                    } == true
                }
                val register = (assignment.value as OneRegisterInstruction).registerA
                init.addInstructionsAtControlFlowLabel(assignment.index, """
                    invoke-static/range {v$register .. v$register}, $CODEC->includeCacheColumn([Ljava/lang/String;)[Ljava/lang/String;
                    move-result-object v$register
                """.trimIndent())
            }
        }
    }
}

private fun readJackson(model: String, data: String, scratch: String) = """
    if-eqz $data, :morphe_metadata_end
    const-string $scratch, "$KEY"
    invoke-virtual {$data, $scratch}, $NODE->get($STRING)$NODE
    move-result-object $data
    if-eqz $data, :morphe_metadata_end
    invoke-virtual {$data}, $NODE->toString()$STRING
    move-result-object $data
    invoke-static {$data}, $CODEC->decode($STRING)$MAP
    move-result-object $data
    invoke-interface {$model}, $CARRIER->$THING_METADATA_GETTER
    move-result-object $scratch
    invoke-interface {$scratch, $data}, $MAP->putAll($MAP)V
    :morphe_metadata_end
""".trimIndent()

private fun MutableClass.addMetadataMap(nativeJson: Boolean = false) {
    check(interfaces.add(CARRIER))
    val access = if (nativeJson) AccessFlags.PUBLIC.value else AccessFlags.PRIVATE.value
    val field = "$type->$KEY:$MAP"
    check(fields.add(ImmutableField(type, KEY, MAP, access, null, null, null).toMutable()))
    methods.add(newMethod(type, "getPatchedditMetadata", emptyList(), MAP, 2, """
        iget-object v0, p0, $field
        if-nez v0, :ready
        new-instance v0, Ljava/util/LinkedHashMap;
        invoke-direct {v0}, Ljava/util/LinkedHashMap;-><init>()V
        iput-object v0, p0, $field
        :ready
        return-object v0
    """.trimIndent(), AccessFlags.PUBLIC.value or AccessFlags.FINAL.value or AccessFlags.DECLARED_SYNCHRONIZED.value))
}

private fun MutableClass.addLoganMetadata(model: String) {
    val parse = methods.single { it.name == "parseField" && it.parameterTypes.first() == model }
    val parser = parse.parameterTypes.last().toString()
    wrapMorpheHook(this, parse, before = """
        const-string v0, "$KEY"
        invoke-virtual {v0, p2}, $STRING->equals($OBJECT)Z
        move-result v0
        if-eqz v0, :morphe_default_json_field
        const-class v0, $OBJECT
        invoke-static {v0}, $LOGAN->mapperFor(Ljava/lang/Class;)$LOGAN_MAPPER
        move-result-object v0
        invoke-virtual {v0, p3}, $LOGAN_MAPPER->parse($parser)$OBJECT
        move-result-object v0
        instance-of v1, v0, $MAP
        if-eqz v1, :morphe_end_json_field
        check-cast v0, $MAP
        invoke-interface {p1}, $CARRIER->$THING_METADATA_GETTER
        move-result-object v1
        invoke-interface {v1, v0}, $MAP->putAll($MAP)V
        :morphe_end_json_field
        return-void
        :morphe_default_json_field
    """.trimIndent())
    val native = methods.single { it.name == "serialize" && it.parameterTypes.first() == model }
    val original = checkNotNull(native.implementation)
    val write = ImmutableMethod(type, native.name, native.parameters, native.returnType, native.accessFlags,
        native.annotations, native.hiddenApiRestrictions, ImmutableMethodImplementation(
            original.registerCount + 4, original.instructions, original.tryBlocks, original.debugItems,
        )).toMutable()
    // Keep an untouched copy of the arguments: the native writer reuses the model register.
    val base = original.registerCount - 4
    write.addInstructions(0, """
        move-object/16 v$base, p0
        move-object/16 v${base + 1}, p1
        move-object/16 v${base + 2}, p2
        move/16 v${base + 3}, p3
    """.trimIndent())
    check(methods.remove(native) && methods.add(write))
    val generator = write.parameterTypes[1].toString()
    val code = write.implementation!!.instructions.toList()
    val end = code.lastIndex - 2
    check(code[end].opcode == Opcode.IF_EQZ && code.last().opcode == Opcode.RETURN_VOID)
    val fieldName = code.mapNotNull { it.getReference<MethodReference>() }.first {
        it.definingClass == generator && it.parameterTypes.map(CharSequence::toString) == listOf(STRING)
    }
    // Keep the mapper's native start/end-object behavior, including inline serialization.
    write.addInstructionsAtControlFlowLabel(end, """
        invoke-interface {p1}, $CARRIER->$THING_METADATA_GETTER
        move-result-object v0
        invoke-interface {v0}, $MAP->isEmpty()Z
        move-result v1
        if-nez v1, :morphe_metadata_written
        const-string v1, "$KEY"
        invoke-virtual {p2, v1}, $fieldName
        const-class v1, $OBJECT
        invoke-static {v1}, $LOGAN->mapperFor(Ljava/lang/Class;)$LOGAN_MAPPER
        move-result-object v1
        const/4 v2, 0x1
        invoke-virtual {v1, v0, p2, v2}, $LOGAN_MAPPER->serialize($OBJECT${generator}Z)V
        :morphe_metadata_written
        nop
    """.trimIndent())
}

private fun MutableMethod.addMetadataBeforeReturns(method: String) = atReturns(Opcode.RETURN_VOID,
    "invoke-static/range {p0 .. p1}, $CODEC->$method($CARRIER$PARCEL)V",
)

private fun MutableMethod.atReturns(opcode: Opcode, hook: String) {
    val returns = implementation!!.instructions.indices.filter { implementation!!.instructions[it].opcode == opcode }
    check(returns.isNotEmpty())
    returns.asReversed().forEach { addInstructionsAtControlFlowLabel(it, hook) }
}

private fun newMethod(owner: String, name: String, params: List<String>, returns: String, registers: Int,
                      body: String, flags: Int = AccessFlags.PUBLIC.value): MutableMethod =
    ImmutableMethod(owner, name, params.map { ImmutableMethodParameter(it, null, null) }, returns,
        flags, null, null, MutableMethodImplementation(registers)).toMutable().apply { addInstructions(0, body) }

private fun Method.matches(name: String, params: List<String>, returns: String) =
    this.name == name && parameterTypes.map(CharSequence::toString) == params && returnType == returns

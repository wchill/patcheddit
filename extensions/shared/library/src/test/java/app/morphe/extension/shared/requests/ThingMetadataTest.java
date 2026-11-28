/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.extension.shared.requests;

import org.json.JSONObject;
import org.junit.Test;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ThingMetadataTest {
    @Test
    public void readsOnlyTheThingMetadataObjectAndPreservesModelEdits() throws Exception {
        Map<String, Object> metadata = new LinkedHashMap<>();
        ThingMetadataCarrier model = () -> metadata;
        JSONObject data = new JSONObject("{\"id\":\"abc\",\"patchedditMetadata\":{"
                + "\"flag\":false,\"nested\":{\"items\":[1,null,\"value\"]}}}");
        ThingMetadata.readThing(model, data);
        assertEquals(Map.of("flag", false, "nested", Map.of("items", Arrays.asList(1, null, "value"))), metadata);
        assertFalse(metadata.containsKey("id"));
        metadata.remove("flag");
        metadata.put("extraEmoji", "badge");
        assertEquals(metadata, ThingMetadata.decode(ThingMetadata.encode(metadata)));
    }

    @Test
    public void missingAndNonObjectMetadataDoNotAffectTheThing() throws Exception {
        Map<String, Object> metadata = new LinkedHashMap<>();
        ThingMetadataCarrier model = () -> metadata;
        ThingMetadata.readThing(model, new JSONObject("{\"patchedditMetadata\":[]}"));
        ThingMetadata.readThing(model, new JSONObject("{}"));
        assertTrue(metadata.isEmpty());
    }
}

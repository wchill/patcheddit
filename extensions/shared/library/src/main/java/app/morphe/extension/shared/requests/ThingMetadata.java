/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.extension.shared.requests;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.Parcel;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

public final class ThingMetadata {
    public static final String KEY = "patchedditMetadata";
    private static final String COLUMN = "patcheddit_metadata";
    private static final int PARCEL_TAG = 0x50434D44;
    private static final int MAX_DEPTH = 64;
    private static final Logger LOG = Logger.getLogger("PatchedditThingMetadata");

    private ThingMetadata() {}

    public static void readThing(Object model, JSONObject data) {
        if (model instanceof ThingMetadataCarrier && data != null && data.has(KEY)) {
            ((ThingMetadataCarrier) model).getPatchedditMetadata().putAll(decode(data.optJSONObject(KEY)));
        }
    }

    public static Map<String, Object> decode(String object) {
        if (object == null || !object.trim().startsWith("{")) return new LinkedHashMap<>();
        try {
            return map(new JSONObject(object), 0);
        } catch (JSONException failure) {
            LOG.warning("Ignoring invalid Patcheddit Thing metadata.");
            return new LinkedHashMap<>();
        }
    }

    public static Map<String, Object> decode(JSONObject object) {
        if (object == null) return new LinkedHashMap<>();
        try {
            return map(object, 0);
        } catch (JSONException failure) {
            LOG.warning("Ignoring invalid Patcheddit Thing metadata.");
            return new LinkedHashMap<>();
        }
    }

    private static Map<String, Object> map(JSONObject object, int depth) throws JSONException {
        Map<String, Object> result = new LinkedHashMap<>();
        for (Iterator<String> keys = object.keys(); keys.hasNext(); ) {
            String key = keys.next();
            result.put(key, decodeValue(object.get(key), depth + 1));
        }
        return result;
    }

    private static Object decodeValue(Object value, int depth) throws JSONException {
        if (depth > MAX_DEPTH) throw new JSONException("Thing metadata is nested too deeply.");
        if (value == JSONObject.NULL) return null;
        if (value instanceof JSONObject) return map((JSONObject) value, depth);
        if (value instanceof JSONArray) {
            JSONArray array = (JSONArray) value;
            List<Object> list = new ArrayList<>(array.length());
            for (int i = 0; i < array.length(); i++) list.add(decodeValue(array.get(i), depth + 1));
            return list;
        }
        return value;
    }

    public static String encode(Map<String, Object> data) {
        if (data.isEmpty()) return null;
        try {
            return encodeValue(data, 0).toString();
        } catch (JSONException failure) {
            LOG.warning("Could not encode Patcheddit Thing metadata as JSON.");
            return null;
        }
    }

    private static Object encodeValue(Object value, int depth) throws JSONException {
        if (depth > MAX_DEPTH) throw new JSONException("Thing metadata is nested too deeply.");
        if (value == null) return JSONObject.NULL;
        if (value instanceof Map<?, ?>) {
            JSONObject object = new JSONObject();
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
                if (!(entry.getKey() instanceof String)) throw new JSONException("Metadata keys must be strings.");
                object.put((String) entry.getKey(), encodeValue(entry.getValue(), depth + 1));
            }
            return object;
        }
        if (value instanceof List<?>) {
            JSONArray array = new JSONArray();
            for (Object element : (List<?>) value) array.put(encodeValue(element, depth + 1));
            return array;
        }
        if (value instanceof Number || value instanceof Boolean || value instanceof String) return value;
        throw new JSONException("Metadata values must be JSON-compatible.");
    }

    public static void readParcel(ThingMetadataCarrier model, Parcel parcel) {
        int position = parcel.dataPosition();
        if (parcel.dataAvail() < 4) return;
        if (parcel.readInt() != PARCEL_TAG) {
            parcel.setDataPosition(position);
            return;
        }
        String metadata = parcel.readString();
        if (metadata != null) model.getPatchedditMetadata().putAll(decode(metadata));
    }

    public static void writeParcel(ThingMetadataCarrier model, Parcel parcel) {
        String metadata = encode(model.getPatchedditMetadata());
        if (metadata != null) {
            parcel.writeInt(PARCEL_TAG);
            parcel.writeString(metadata);
        }
    }

    public static void readCursor(ThingMetadataCarrier model, Cursor row) {
        int index = row.getColumnIndex(COLUMN);
        if (index >= 0 && !row.isNull(index)) model.getPatchedditMetadata().putAll(decode(row.getString(index)));
    }

    public static void writeValues(ThingMetadataCarrier model, ContentValues row) {
        String data = encode(model.getPatchedditMetadata());
        if (data != null) row.put(COLUMN, data);
    }

    public static void writeThing(JSONObject thing, ContentValues row) {
        JSONObject data = thing.optJSONObject(KEY);
        if (data != null) {
            String encoded = encode(decode(data));
            if (encoded != null) row.put(COLUMN, encoded);
        }
    }

    public static String[] includeCacheColumn(String[] projection) {
        String[] result = Arrays.copyOf(projection, projection.length + 1);
        result[projection.length] = COLUMN;
        return result;
    }

    public static void ensureCacheColumn(SQLiteDatabase database, String table) {
        // Called from the native helper's onOpen on both existing and newly created caches.
        database.beginTransaction();
        try {
            try (Cursor columns = database.rawQuery("PRAGMA table_info(" + table + ")", null)) {
                int name = columns.getColumnIndexOrThrow("name");
                while (columns.moveToNext()) {
                    if (COLUMN.equals(columns.getString(name))) {
                        database.setTransactionSuccessful();
                        return;
                    }
                }
            }
            database.execSQL("ALTER TABLE " + table + " ADD COLUMN " + COLUMN + " TEXT");
            database.setTransactionSuccessful();
        } finally {
            database.endTransaction();
        }
    }
}

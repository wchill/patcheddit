/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.extension.shared.requests;

import java.util.Map;

/** Implemented by native post and comment models patched to carry extra JSON fields. */
public interface ThingMetadataCarrier {
    Map<String, Object> getPatchedditMetadata();
}

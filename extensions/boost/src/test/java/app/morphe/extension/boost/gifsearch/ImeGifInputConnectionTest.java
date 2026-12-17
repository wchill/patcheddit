/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.extension.boost.gifsearch;

import org.junit.Test;

import static org.junit.Assert.*;

public class ImeGifInputConnectionTest {
    @Test
    public void acceptsImageFormatsAndPlainTextUrlRepresentations() {
        for (String type : new String[] {
                "image/gif", "image/webp", "image/png", "image/jpeg", "image/avif",
                "image/*", "IMAGE/GIF", "text/plain", "TEXT/PLAIN"
        }) {
            assertTrue(type, ImeGifInputConnection.isSupportedMimeType(type));
        }
    }

    @Test
    public void rejectsExplicitNonImageAttachmentsEvenWithAPublicLink() {
        for (String type : new String[] {
                "application/pdf", "application/octet-stream", "application/*",
                "text/html", "video/mp4", "audio/ogg"
        }) {
            assertFalse(type, ImeGifInputConnection.isSupportedMimeType(type));
        }
    }

    @Test
    public void rejectsMissingTypesAndMalformedImagePrefixes() {
        for (String type : new String[] {null, "", "image", "image/", "image-gif", "notimage/gif", "text/"}) {
            assertFalse(String.valueOf(type), ImeGifInputConnection.isSupportedMimeType(type));
        }
    }
}

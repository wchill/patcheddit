/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */
package app.patcheddit.fixture;

import android.content.ClipDescription;
import android.graphics.Color;
import android.inputmethodservice.InputMethodService;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.inputmethod.InputContentInfo;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Deliberately dictionary-free IME for recording actual keyboard/inset behavior without personal suggestions. */
public final class FixtureInputMethodService extends InputMethodService {
    @Override public boolean onEvaluateFullscreenMode() { return false; }

    @Override public View onCreateInputView() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(35, 40, 48));
        root.setPadding(8, 8, 8, 8);
        TextView heading = new TextView(this);
        heading.setText("Fixture keyboard · no account or personal dictionary");
        heading.setTextColor(Color.WHITE); heading.setTextSize(15);
        root.addView(heading);
        for (String letters : new String[]{"qwertyuiop", "asdfghjkl", "zxcvbnm"}) {
            LinearLayout row = new LinearLayout(this);
            for (char letter : letters.toCharArray()) {
                Button key = new Button(this); key.setText(String.valueOf(letter)); key.setTextSize(13);
                key.setPadding(0, 0, 0, 0);
                key.setOnClickListener(v -> {
                    if (getCurrentInputConnection() != null) getCurrentInputConnection().commitText(String.valueOf(letter), 1);
                });
                row.addView(key, new LinearLayout.LayoutParams(0, dp(40), 1));
            }
            root.addView(row);
        }
        LinearLayout controls = new LinearLayout(this);
        add(controls, "fixture", () -> getCurrentInputConnection().commitText("fixture", 1));
        add(controls, "Clear", () -> getCurrentInputConnection().deleteSurroundingText(16000, 16000));
        add(controls, "GIF", () -> getCurrentInputConnection().commitContent(new InputContentInfo(
                Uri.parse("content://app.patcheddit.fixture.content/owned.gif"),
                new ClipDescription("Owned synthetic GIF", new String[]{"image/gif"}),
                Uri.parse("https://media.giphy.com/media/PatchedditFixture/keyboard/giphy.gif")), 0, new Bundle()));
        add(controls, "Search", () -> getCurrentInputConnection()
                .performEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH));
        add(controls, "Hide", () -> requestHideSelf(0));
        root.addView(controls);
        LinearLayout permissions = new LinearLayout(this);
        Uri fixture = Uri.parse("content://app.patcheddit.fixture.content/owned.gif");
        add(permissions, "Grant", () -> grantUriPermission("com.rubenmayayo.reddit", fixture,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION));
        add(permissions, "Revoke", () -> revokeUriPermission(fixture, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION));
        add(permissions, "Bad", () -> getCurrentInputConnection().commitContent(new InputContentInfo(fixture,
                new ClipDescription("No public URL", new String[]{"image/gif"}), null), 0, new Bundle()));
        add(permissions, "MIME", () -> getCurrentInputConnection().commitContent(new InputContentInfo(fixture,
                new ClipDescription("Unsupported type", new String[]{"application/pdf"}),
                Uri.parse("https://example.com/fixture.pdf")), 0, new Bundle()));
        root.addView(permissions);
        return root;
    }

    private void add(LinearLayout parent, String label, Runnable action) {
        Button key = new Button(this); key.setText(label); key.setTextSize(13);
        key.setPadding(0, 0, 0, 0);
        key.setOnClickListener(v -> { if (getCurrentInputConnection() != null) action.run(); });
        parent.addView(key, new LinearLayout.LayoutParams(0, dp(42), 1));
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}

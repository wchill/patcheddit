/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */
package app.patcheddit.fixture;

import android.app.Activity;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.util.AttributeSet;
import android.view.ContentInfo;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.FrameLayout;

import org.json.JSONObject;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

/** Public synthetic native-view exercises; no Reddit writes or account replacement. */
@SuppressWarnings("deprecation")
public final class BoostFeatureShowcaseDeviceTest {
    private static final String E = "app.morphe.extension.boost.";
    private final Map<String, Object> original = new LinkedHashMap<>();
    private Context context;
    private ClassLoader loader;
    private SharedPreferences prefs;
    private Activity activity;
    private LinearLayout rows;
    private TextView heading;
    private boolean record;
    private final List<android.app.Dialog> dialogs = new ArrayList<>();

    public static void run(Context context, Bundle args) throws Exception {
        new BoostFeatureShowcaseDeviceTest().verify(context, args);
    }

    private void verify(Context target, Bundle args) throws Exception {
        context = target;
        loader = context.getClassLoader();
        prefs = PreferenceManager.getDefaultSharedPreferences(context);
        record = "true".equals(args.getString("record"));
        String scenario = args.getString("case");
        activity = PatchedditInstrumentation.instance.startActivitySync(new Intent()
                .setClassName(context, "com.rubenmayayo.reddit.ui.preferences.v2.SettingsActivityCompat")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try {
            onMain(() -> {
                ScrollView scroll = new ScrollView(activity);
                rows = new LinearLayout(activity);
                rows.setOrientation(LinearLayout.VERTICAL);
                rows.setPadding(24, 32, 24, 32);
                rows.setBackgroundColor(Color.WHITE);
                scroll.addView(rows);
                activity.setContentView(scroll);
                heading = label("Public fixture: " + scenario);
                label("Normal Boost 1.14.5 · synthetic data · no account changes");
                return null;
            });
            pause(8000);
            switch (scenario) {
                case "02-archive-links" -> archive();
                case "03-snackbar" -> snackbar();
                case "05-filtered-page" -> filteredPage();
                case "08-settings" -> settingsUi();
                case "09-search-discovery" -> discovery();
                case "10-editor-hosting" -> hosting();
                case "11-crashlytics" -> crashlytics();
                case "13-code-blocks" -> code();
                case "15-hide-index" -> hideIndex();
                case "16-markdown-links" -> markdown();
                case "18-escaped-urls" -> escaped();
                case "20-random" -> random();
                case "28-editor-preview" -> editorPreview();
                case "29-flair" -> flair();
                case "31-comment-collapse" -> collapse();
                case "32-profile-tabs" -> profileTabs();
                case "33-thread-colors" -> threadColors();
                case "34-sidebar-trending" -> sidebar();
                case "35-gif-url" -> gif();
                case "36-feed-end" -> feedEnd();
                case "37-strip-query" -> query();
                case "44-keyboard-gif" -> ime();
                case "45-image-dismissal" -> dismiss();
                case "47-upload-provider" -> uploadProvider();
                default -> throw new AssertionError("Unknown public fixture: " + scenario);
            }
            onMain(() -> { label("PASS: assertions completed for " + scenario); return null; });
            pause(3000);
        } finally {
            onMain(() -> {
                for (android.app.Dialog dialog : dialogs) dialog.dismiss();
                activity.finish();
                return null;
            });
            SharedPreferences.Editor restore = prefs.edit();
            for (var entry : original.entrySet()) {
                Object value = entry.getValue();
                if (value == null) restore.remove(entry.getKey());
                else if (value instanceof Boolean) restore.putBoolean(entry.getKey(), (Boolean) value);
                else if (value instanceof Integer) restore.putInt(entry.getKey(), (Integer) value);
                else restore.putString(entry.getKey(), (String) value);
            }
            check(restore.commit(), "Could not restore public fixture preferences");
        }
    }

    private void archive() throws Exception {
        put("morphe_patch_add_archive_links_to_context_menu", true);
        Class<?> helper = type(E + "utils.SettingsUtils");
        String[] keys = {"wayback", "archive_is", "wallhop", "smry", "removepaywall", "freedium", "unwall"};
        for (String key : keys) put("morphe_boost_archive_" + key, true);
        ArrayList<Object> options = new ArrayList<>();
        onMain(() -> { helper.getMethod("addMenuOptions", List.class).invoke(null, options); return null; });
        List<?> sources = (List<?>) field(options.get(1), "F").get(options.get(1));
        check(sources.size() == 7, "Enabled archive services missing");
        onMain(() -> {
            label("Happy: seven native archive menu options");
            for (Object option : sources) label((String) field(option, "z").get(option));
            View menu = openMenu("https://example.com/a?fixture=1#part");
            menu.getClass().getMethod("setMenuOptions", List.class).invoke(menu, sources);
            return null;
        });
        pause(2500);
        for (String key : keys) put("morphe_boost_archive_" + key, false);
        options.clear();
        onMain(() -> { helper.getMethod("addMenuOptions", List.class).invoke(null, options); return null; });
        check("All archivers disabled".equals(field(options.get(1), "z").get(options.get(1)))
                && !field(options.get(1), "D").getBoolean(options.get(1)), "Disabled archive menu remained active");
        onMain(() -> {
            for (android.app.Dialog dialog : dialogs) dialog.dismiss();
            openMenu("https://example.com/a?fixture=1#part");
            label("Sad: All archivers disabled (disabled native item)");
            return null;
        });
        Method strip = helper.getDeclaredMethod("stripQueryParameters", String.class);
        strip.setAccessible(true);
        check("https://example.com/a#part".equals(strip.invoke(null, "https://example.com/a?q=a%2Fb#part")),
                "Archive query stripping lost fragment");
        onMain(() -> { label("Edge: encoded query removed; #part retained"); return null; });
    }

    private void snackbar() throws Exception {
        put("morphe_patch_anchor_boost_snackbars_above_bottom_navigation", true);
        TextView navigation = onMain(() -> {
            TextView bar = new TextView(activity);
            bar.setText("Synthetic bottom navigation");
            bar.setTextColor(Color.WHITE);
            bar.setBackgroundColor(Color.DKGRAY);
            bar.setGravity(android.view.Gravity.CENTER);
            bar.setId(activity.getResources().getIdentifier("bottom_navigation_view", "id", context.getPackageName()));
            ((ViewGroup) activity.findViewById(android.R.id.content)).addView(bar,
                    new FrameLayout.LayoutParams(-1, 180, android.view.Gravity.BOTTOM));
            return bar;
        });
        PatchedditInstrumentation.instance.waitForIdleSync();
        onMain(() -> {
            Class<?> type = type("com.google.android.material.snackbar.Snackbar");
            Object bar = type.getMethod("j", View.class, CharSequence.class, int.class)
                    .invoke(null, rows, "Synthetic Snackbar — no post action", 8000);
            type.getMethod("m").invoke(bar);
            Object anchor = type("com.google.android.material.snackbar.BaseTransientBottomBar")
                    .getMethod("c").invoke(bar);
            check(anchor == navigation, "Native Snackbar show did not apply the patched visible navigation anchor");
            label("Happy: native Snackbar is anchored above visible navigation");
            return null;
        });
        pause(3000);
        onMain(() -> {
            try {
                Class<?> legacyType = type("com.aurelhubert.ahbottomnavigation.AHBottomNavigation");
                View legacy;
                try { legacy = (View) legacyType.getConstructor(Context.class).newInstance(activity); }
                catch (NoSuchMethodException absent) {
                    legacy = (View) legacyType.getConstructor(Context.class, AttributeSet.class).newInstance(activity, null);
                }
                legacy.setVisibility(View.GONE);
                ((ViewGroup) activity.findViewById(android.R.id.content)).addView(legacy,
                        new FrameLayout.LayoutParams(-1, 200, android.view.Gravity.BOTTOM));
                Object anchor = type(E + "utils.BoostSnackbarAnchor").getMethod("anchorFor", ViewGroup.class, View.class, View.class)
                        .invoke(null, (ViewGroup) activity.findViewById(android.R.id.content), null, null);
                check(anchor == navigation, "Hidden real legacy AH view replaced the visible navigation anchor");
                label("Hidden native AH navigation does not steal the visible Material anchor");
            } catch (ClassNotFoundException absentFromStock) {
                label("Legacy AH class absent from stock1.14.5; native Material-only host tested");
            }
            return null;
        });
        onMain(() -> {
            navigation.setVisibility(View.GONE);
            Class<?> helper = type(E + "utils.BoostSnackbarAnchor");
            check(helper.getMethod("anchorFor", ViewGroup.class, View.class, View.class)
                    .invoke(null, (ViewGroup) activity.findViewById(android.R.id.content), null, null) == null,
                    "Hidden navigation still supplied an anchor");
            check(helper.getMethod("anchorFor", ViewGroup.class, View.class, View.class)
                    .invoke(null, null, null, null) == null, "Missing parent supplied an anchor");
            label("Sad/edge: hidden navigation and missing parent do not create stale anchors");
            return null;
        });
    }

    private void hosting() throws Exception {
        Class<?> settings = type(E + "upload.ExternalImageUploadSettings");
        for (String provider : new String[]{"imgur_free", "imgbb", "reddit", "invalid"}) {
            put("morphe_boost_external_image_host", provider);
            put("morphe_boost_imgbb_api_key", "");
            String actual = (String) settings.getMethod("getEditorProvider").invoke(null);
            check(actual.equals(provider.equals("imgbb") ? "imgbb" : "imgur_free"), "Wrong editor provider");
            String summary = (String) settings.getMethod("summary").invoke(null);
            onMain(() -> { label(provider + " → " + actual + "\n" + summary); return null; });
            pause(1000);
        }
        put("morphe_boost_external_image_host", "imgbb");
        put("morphe_boost_imgbb_api_key", "synthetic-key-not-a-credential");
        check(((String) settings.getMethod("summary").invoke(null)).contains("configured"),
                "Synthetic configured-key state missing");
        Object uploader = type(E + "upload.ExternalImageUploadFactory")
                .getMethod("createImgBbUploader").invoke(null);
        Class<?> listener = type("as1");
        int[] failures = {0};
        java.util.concurrent.CountDownLatch failed = new java.util.concurrent.CountDownLatch(1);
        Object callback = java.lang.reflect.Proxy.newProxyInstance(loader, new Class<?>[]{listener},
                (proxy, method, args) -> {
                    if (method.getName().equals("d")) {
                        check(args.length == 2 && args[0] instanceof Exception && args[1] instanceof String,
                                "Native uploader failure prototype mismatch");
                        failures[0]++;
                        failed.countDown();
                    }
                    return null;
                });
        Method upload = type("zr1").getMethod("c",
                type("com.rubenmayayo.reddit.models.imgur.Upload"), type("aa2$b"), listener);
        upload.invoke(uploader, null, null, callback);
        check(failed.await(5, TimeUnit.SECONDS) && failures[0] == 1,
                "Missing image did not reach native (Exception,String) callback");
        onMain(() -> { label("Edge: configured state checked without showing a real API key or uploading"); return null; });
        onMain(() -> { label("Sad: missing image safely reached native (Exception, String) failure callback"); return null; });
    }

    private void filteredPage() throws Exception {
            put("morphe_patch_auto_load_next_page_after_filtered_results", true);
            Method load = type(E + "utils.BoostFilteredPageAutoLoad")
                    .getMethod("onPageFiltered", View.class, View.OnClickListener.class);
            int[] calls = {0};
            View.OnClickListener next = view -> {
                calls[0]++;
                label("Auto-loaded synthetic next page " + calls[0]);
            };
            for (int i = 0; i < 5; i++) {
                check((Boolean) onMain(() -> load.invoke(null, rows, next)), "Filtered page did not schedule continuation");
                PatchedditInstrumentation.instance.waitForIdleSync();
                pause(500);
            }
            check(calls[0] == 5, "Filtered-page continuation was not posted");
            check(!(Boolean) onMain(() -> load.invoke(null, rows, next)), "Filtered-page limit failed");
            check(!(Boolean) onMain(() -> load.invoke(null, null, next)), "Null view scheduled a page");
            put("morphe_patch_auto_load_next_page_after_filtered_results", false);
            check(!(Boolean) onMain(() -> load.invoke(null, rows, next)), "Disabled auto-load still ran");
            onMain(() -> { label("Sad/edge: sixth page bounded; null input and disabled patch do not auto-load"); return null; });
        }

        private void feedEnd() throws Exception {
            put("morphe_patch_show_end_of_feed", true);
            Class<?> reddit = type("net.dean.jraw.RedditClient");
            Class<?> agent = type("net.dean.jraw.http.UserAgent");
            var agentConstructor = agent.getDeclaredConstructor(String.class);
            agentConstructor.setAccessible(true);
            Object client = reddit.getConstructor(agent).newInstance(
                    agentConstructor.newInstance("android:patcheddit-fixture:1"));
            Class<?> paginator = type("net.dean.jraw.paginators.Paginator");
            Object empty = type("net.dean.jraw.paginators.SpecificPaginator")
                    .getConstructor(reddit, String[].class).newInstance(client, new String[0]);
            field(empty, "focusedStarted").setBoolean(empty, true);
            check(!(Boolean) paginator.getMethod("hasNext").invoke(empty), "Owned empty paginator still has a next page");
            Class<?> footer = type(E + "utils.BoostFeedEndFooter");
            Field last = footer.getDeclaredField("lastPaginator");
            last.setAccessible(true);
            Object before = last.get(null);
            try {
                View list = onMain(() -> {
                    FrameLayout frame = new FrameLayout(activity);
                    rows.addView(frame, new LinearLayout.LayoutParams(-1, 700));
                    View view = new View(activity);
                    frame.addView(view, new FrameLayout.LayoutParams(-1, -1));
                    return view;
                });
                footer.getMethod("onLoadPage", paginator).invoke(null, empty);
                onMain(() -> {
                    footer.getMethod("onAppendPage", Object.class, View.class, List.class)
                            .invoke(null, null, list, List.of());
                    return null;
                });
                PatchedditInstrumentation.instance.waitForIdleSync();
                check((Integer) footer.getMethod("reservedHeight", View.class).invoke(null, list) > 0,
                        "Exhausted feed did not reserve footer clearance");
                pause(2500);
                onMain(() -> { footer.getMethod("onReplacePage", View.class).invoke(null, list); return null; });
                check((Integer) footer.getMethod("reservedHeight", View.class).invoke(null, list) == 0,
                        "Replacing feed retained stale footer clearance");
                onMain(() -> { label("Happy/edge: end footer shown; replacement removes reserved space"); return null; });
            } finally {
                last.set(null, before);
            }
        }

        private void uploadProvider() throws Exception {
            put("morphe_patch_use_reddit_for_image_uploads", true);
            Method provider = type("we2").getMethod("c", String.class);
            for (String key : new String[]{"uploader_submit", "uploader_submit_multiple"}) {
                String actual = (String) provider.invoke(null, key);
                check("reddit".equals(actual), "Remote configuration overrode Reddit post/gallery hosting");
                onMain(() -> { label(key + " → " + actual); return null; });
            }
            String unrelated = (String) provider.invoke(null, "patcheddit_synthetic_unrelated_config");
            put("morphe_patch_use_reddit_for_image_uploads", false);
            check(java.util.Objects.equals(unrelated, provider.invoke(null, "patcheddit_synthetic_unrelated_config")),
                    "Upload override changed an unrelated remote setting");
            onMain(() -> {
                label("Edge: unrelated setting unchanged; off state reached native configuration");
                label("No upload, post, gallery submission, or account change performed");
                return null;
            });
        }
    private void code() throws Exception {
        String input = "<p>```java</p><p>int value = 1;<br>return value;</p><p>```</p>";
        String fixed = (String) type(E + "codeblock.CodeBlockHtmlNormalizer")
                .getMethod("normalize", String.class).invoke(null, input);
        check(fixed.contains("<pre><code>") && fixed.contains("return value;"), "Code block not normalized");
        onMain(() -> {
            label("Happy: native renderer shows normalized fenced code");
            TextView rendered = (TextView) type("com.rubenmayayo.reddit.ui.customviews.LinkTextView")
                    .getConstructor(Context.class).newInstance(activity);
            rendered.setTextColor(Color.BLACK);
            rendered.getClass().getMethod("setTextHtmlParsed", String.class).invoke(rendered, fixed);
            rows.addView(rendered);
            return null;
        });
        Method normalize = type(E + "codeblock.CodeBlockHtmlNormalizer").getMethod("normalize", String.class);
        check(normalize.invoke(null, new Object[]{null}) == null, "Null code body changed");
        check("<p>ordinary text</p>".equals(normalize.invoke(null, "<p>ordinary text</p>")),
                "Ordinary prose was rewritten");
        onMain(() -> { label("Sad/edge: null and ordinary prose preserved"); return null; });
    }

    private void escaped() throws Exception {
        Class<?> fix = type("app.morphe.extension.shared.fixes.links.EscapedUrls");
        String input = new JSONObject().put("kind", "t1").put("data", new JSONObject()
                .put("body", "https://example.com/a\\_b and `https://example.com/code\\_x`")).toString();
        String fixed = (String) fix.getMethod("repairRedditResponse", String.class).invoke(null, input);
        String body = new JSONObject(fixed).getJSONObject("data").getString("body");
        check(body.contains("/a_b") && body.contains("code\\_x"), "Escaped URL or code protection wrong");
        check("{invalid".equals(fix.getMethod("repairRedditResponse", String.class).invoke(null, "{invalid")),
                "Unrelated invalid data changed");
        onMain(() -> {
            label("Input: escaped URL plus inline-code example");
            label("https://example.com/a\\_b");
            label("Happy/edge output: " + body);
            label("Sad: unrelated invalid response is unchanged");
            return null;
        });
    }

    private EditText editor() throws Exception {
        return onMain(() -> {
            EditText editor = new EditText(activity);
            editor.setSingleLine(false);
            editor.setTextColor(Color.BLACK);
            editor.setShowSoftInputOnFocus(false);
            rows.addView(editor, new LinearLayout.LayoutParams(-1, -2));
            return editor;
        });
    }

    private void editorPreview() throws Exception {
        put("morphe_patch_preview_images_in_the_editor", true);
        Class<?> transport = Class.forName("app.patcheddit.fixture.BoostInlineMediaDeviceTest");
        Method install = transport.getDeclaredMethod("installTransport", Context.class);
        install.setAccessible(true);
        install.invoke(null, context);
        EditText editor = editor();
        onMain(() -> {
            editor.setText("https://i.imgur.com/PatchedditSyntheticPreview.png");
            type(E + "upload.EditorImagePreview").getMethod("bind", EditText.class).invoke(null, editor);
            return null;
        });
        long deadline = android.os.SystemClock.elapsedRealtime() + 15000;
        while (!(Boolean) onMain(() -> loadedImage(rows.findViewWithTag("morphe_boost_editor_image_preview_issue66_v1")))) {
            check(android.os.SystemClock.elapsedRealtime() < deadline, "Synthetic editor image did not load");
            Thread.sleep(40);
        }
        check(onMain(() -> rows.findViewWithTag("morphe_boost_editor_image_preview_issue66_v1") != null),
                "Editor preview container not attached");
        onMain(() -> { label("Happy: native editor preview loaded actual synthetic PNG bytes through Glide"); return null; });
        pause(2500);
        onMain(() -> {
            editor.setText("https://i.imgur.com/PatchedditSyntheticPreview.png\n"
                    + "https://i.imgur.com/PatchedditSyntheticPreview2.png\n"
                    + "https://i.imgur.com/PatchedditSyntheticPreview.gif\n"
                    + "https://i.imgur.com/PatchedditSyntheticPreview.png");
            return null;
        });
        long multipleDeadline = android.os.SystemClock.elapsedRealtime() + 15000;
        while (!(Boolean) onMain(() -> {
            View container = rows.findViewWithTag("morphe_boost_editor_image_preview_issue66_v1");
            return container instanceof ViewGroup && ((ViewGroup) container).getChildCount() == 3
                    && drawableCount(container) == 3;
        })) {
            check(android.os.SystemClock.elapsedRealtime() < multipleDeadline, "Multiple native editor previews/GIF did not load");
            Thread.sleep(50);
        }
        onMain(() -> { ((ScrollView) rows.getParent()).fullScroll(View.FOCUS_DOWN);
            label("Edge: three unique native PNG/PNG/GIF previews; duplicate URL suppressed"); return null; });
        pause(1800);
        onMain(() -> {
            editor.setText("https://i.imgur.com/PatchedditSyntheticPreview.png");
            editor.setText("https://i.imgur.com/PatchedditSyntheticPreview2.png");
            editor.setText("https://example.com/unsupported.txt");
            return null;
        });
        Thread.sleep(350);
        check(onMain(() -> rows.findViewWithTag("morphe_boost_editor_image_preview_issue66_v1").getVisibility() == View.GONE),
                "Rapid edit to an unsupported URL retained stale previews");
        String corrupt = "https://i.imgur.com/PatchedditSyntheticCorrupt.png";
        onMain(() -> { editor.setText(corrupt); return null; });
        long corruptDeadline = android.os.SystemClock.elapsedRealtime() + 10000;
        while (!BoostInlineMediaDeviceTest.REQUESTS.containsKey(corrupt)) {
            check(android.os.SystemClock.elapsedRealtime() < corruptDeadline, "Native corrupt preview request did not execute");
            Thread.sleep(50);
        }
        Thread.sleep(350);
        check(onMain(() -> drawableCount(rows.findViewWithTag("morphe_boost_editor_image_preview_issue66_v1")) == 0
                        && editor.getText().toString().equals(corrupt)), "Corrupt preview changed draft or claimed a decoded image");
        onMain(() -> { editor.setText("ordinary draft without image URL"); return null; });
        Thread.sleep(400);
        check(onMain(() -> rows.findViewWithTag("morphe_boost_editor_image_preview_issue66_v1").getVisibility() == View.GONE),
                "Removing URL left editor preview visible");
        onMain(() -> { label("Sad/edge: URL removed; preview hides, original draft stays editable"); return null; });
        put("morphe_patch_preview_images_in_the_editor", false);
        EditText disabled = editor();
        onMain(() -> {
            disabled.setText("https://i.imgur.com/PatchedditSyntheticPreview.png");
            Class<?> helper = type(E + "upload.EditorImagePreview");
            helper.getMethod("bind", EditText.class).invoke(null, disabled);
            return null;
        });
        Thread.sleep(300);
        Field sessions = type(E + "upload.EditorImagePreview").getDeclaredField("SESSIONS");
        sessions.setAccessible(true);
        check(onMain(() -> !((Map<?, ?>) sessions.get(null)).containsKey(disabled)),
                "Disabled editor preview installed a new native watcher");
        onMain(() -> { label("Sad: unsupported/corrupt/disabled previews preserve draft and provider state"); return null; });
    }

    private static int drawableCount(View root) {
        int count = root instanceof android.widget.ImageView
                && ((android.widget.ImageView) root).getDrawable() != null ? 1 : 0;
        if (root instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) root).getChildCount(); i++)
            count += drawableCount(((ViewGroup) root).getChildAt(i));
        return count;
    }

    private void flair() throws Exception {
        Method color = type(E + "utils.BoostFlairContrast").getMethod("readableTextColor", int.class, int.class);
        for (int background : new int[]{Color.WHITE, Color.BLACK, Color.YELLOW, Color.BLUE}) {
            int result = (Integer) color.invoke(null, background, background);
            check(result != background, "Unreadable same-color flair retained");
            onMain(() -> {
                TextView sample = label("Native contrast helper · flair sample");
                sample.setBackgroundColor(background);
                sample.setTextColor(result);
                return null;
            });
        }
        check((Integer) color.invoke(null, Color.BLACK, Color.WHITE) == Color.BLACK,
                "Already readable flair changed unnecessarily");
        onMain(() -> { label("Edge: existing black-on-white contrast preserved"); return null; });
    }

    private void gif() throws Exception {
        put("morphe_patch_preview_images_in_the_editor", false);
        EditText editor = editor();
        Object[] formatting = {null};
        onMain(() -> {
            Object bar = type("com.rubenmayayo.reddit.ui.customviews.FormattingBar")
                    .getConstructor(Context.class, AttributeSet.class).newInstance(activity, null);
            formatting[0] = bar;
            bar.getClass().getMethod("setEditText", EditText.class).invoke(bar, editor);
            editor.setText("before after");
            editor.setSelection(7);
            Method insert = type(E + "gifsearch.GifUrlInsertion").getDeclaredMethod("insertRawUrl", Object.class, String.class);
            insert.setAccessible(true);
            insert.invoke(null, bar, "https://media.giphy.com/media/PatchedditSynthetic/giphy.gif");
            check(editor.getText().toString().contains("PatchedditSynthetic"), "GIF URL did not reach native editor");
            label("Happy: raw GIF URL inserted at the current cursor; nothing submitted");
            return null;
        });
        pause(2500);
        for (int button : new int[]{android.R.id.button2, android.R.id.button1}) {
            onMain(() -> {
                type(E + "gifsearch.GifUrlInsertion").getMethod("open", Object.class).invoke(null, formatting[0]);
                hideDialogKeyboard();
                return null;
            });
            pause(1500);
            onMain(() -> {
                String before = editor.getText().toString();
                View control = dialogView(button);
                check(control != null && control.performClick(), "Native GIF dialog action unavailable");
                check(before.equals(editor.getText().toString()), "Cancel or blank GIF URL changed native editor");
                label(button == android.R.id.button2 ? "Sad: native insertion dialog cancelled"
                        : "Edge: blank URL confirmed without changing editor text");
                return null;
            });
        }
        onMain(() -> {
            editor.setText("left REPLACE right");
            editor.setSelection(5, 12);
            Method insert = type(E + "gifsearch.GifUrlInsertion").getDeclaredMethod("insertRawUrl", Object.class, String.class);
            insert.setAccessible(true);
            String encoded = "https://media.giphy.com/media/PatchedditFixture/Fixture%20Encoded/giphy.gif?x=a%2Fb#part";
            insert.invoke(null, formatting[0], encoded);
            check(editor.getText().toString().contains(encoded)
                            && !editor.getText().toString().contains("REPLACE")
                            && editor.getText().toString().startsWith("left")
                            && editor.getText().toString().endsWith("right"),
                    "Encoded GIF selection replacement lost draft text or URL encoding");
            editor.setSelection(editor.length());
            insert.invoke(null, formatting[0], encoded);
            check(editor.getText().toString().indexOf(encoded) != editor.getText().toString().lastIndexOf(encoded),
                    "Repeated GIF insertion was lost");
            label("Edge: encoded GIF URL, selected-range replacement and repeated insertion preserve surrounding draft");
            return null;
        });
        onMain(() -> {
            editor.setSelection(0, editor.length());
            editor.getText().replace(0, editor.length(), "");
            check(editor.length() == 0, "Synthetic draft could not be discarded");
            label("Sad/edge: synthetic draft discarded; existing saved drafts untouched");
            return null;
        });
    }

    private void query() throws Exception {
        put("morphe_patch_show_strip_query_parameters_option", true);
        put("morphe_boost_strip_query_parameters_default", false);
        Class<?> menuType = type("k32");
        Object[] nativeMenu = onMain(() -> {
            View view = openMenu("https://example.com/a?x=a%2Fb#part");
            Object callback = field(view, "c").get(view);
            return new Object[]{field(callback, "a").get(callback), field(view, "b").get(view)};
        });
        Object menu = nativeMenu[0];
        Class<?> optionType = type("com.rubenmayayo.reddit.ui.customviews.menu.MenuOption");
        List<?> options = (List<?>) nativeMenu[1];
        Object toggle = null;
        for (Object option : options) if (field(option, "a").getInt(option) == 108) toggle = option;
        Class<?> helper = type(E + "utils.LinkQueryParameters");
        check(toggle != null, "Query option missing");
        String original = "https://example.com/a?x=a%2Fb#part";
        Method action = helper.getMethod("actionUrl", menuType, String.class);
        check(original.equals(action.invoke(null, menu, original)), "Unchecked option stripped query");
        onMain(() -> { label("Unchecked: " + original); return null; });
        Object selected = toggle;
        check((Boolean) onMain(() -> helper.getMethod("onClick", menuType, optionType).invoke(null, menu, selected)),
                "Checkbox click was not handled");
        String stripped = (String) action.invoke(null, menu, original);
        check("https://example.com/a#part".equals(stripped), "Checked option lost query/fragment semantics");
        onMain(() -> { label("Checked: " + stripped); return null; });
        Object copy = optionType.getConstructor().newInstance();
        field(copy, "a").setInt(copy, 3);
        helper.getMethod("addMenuOption", menuType, List.class).invoke(null, menu, new ArrayList<>(List.of(copy)));
        check(original.equals(action.invoke(null, menu, original)), "Reopened menu kept the previous choice");
        onMain(() -> { label("Edge: reopen resets unchecked state; clipboard never read or overwritten"); return null; });
    }

    private void ime() throws Exception {
        EditText editor = editor();
        onMain(() -> {
            Class<?> helper = type(E + "gifsearch.ImeGifInputConnection");
            helper.getMethod("enableForEditText", EditText.class).invoke(null, editor);
            ContentInfo payload = new ContentInfo.Builder(ClipData.newPlainText("fixture", "synthetic"),
                    ContentInfo.SOURCE_INPUT_METHOD)
                    .setLinkUri(Uri.parse("https://media.giphy.com/media/PatchedditSynthetic/giphy.gif")).build();
            check(editor.performReceiveContent(payload) == null
                    && editor.getText().toString().contains("PatchedditSynthetic"), "Native IME content was not inserted");
            label("Happy: native receive-content inserted a synthetic keyboard GIF URL");
            Method receive = helper.getDeclaredMethod("handleApi31Content", View.class, ContentInfo.class);
            receive.setAccessible(true);
            ContentInfo unsupported = new ContentInfo.Builder(ClipData.newPlainText("fixture", "no public URL"),
                    ContentInfo.SOURCE_INPUT_METHOD).build();
            String before = editor.getText().toString();
            check(!(Boolean) receive.invoke(null, editor, unsupported) && before.equals(editor.getText().toString()),
                    "Unsupported IME content changed the editor");
            label("Sad/edge: content without public URL rejected; existing editor text preserved");
            return null;
        });
    }

    private void dismiss() throws Exception {
        Method factor = type(E + "media.ImageDismissTuning").getDeclaredMethod("backFactor", int.class);
        factor.setAccessible(true);
        Method selected = type(E + "media.ImageDismissTuning").getDeclaredMethod("selectedValue", Context.class);
        selected.setAccessible(true);
        for (int score : new int[]{12, 13, 50, 100, -1, 200}) {
            put("morphe_boost_image_dismiss_sensitivity", score);
            int bounded = (Integer) selected.invoke(null, context);
            float value = (Float) factor.invoke(null, bounded);
            check(bounded >= 12 && bounded <= 100 && value >= 0.099f && value <= 0.151f,
                    "Dismissal score outside supported limits");
            check(Math.abs(value - (bounded <= 50 ? 0.15f : 0.10f)) < 0.001f, "Wrong boundary threshold");
            onMain(() -> { label("Score " + score + " → " + bounded + "; distance " + Math.round(value * 100) + "%"); return null; });
        }
        onMain(() -> { label("Threshold helper verified; this is not a recorded native-viewer swipe"); return null; });
    }

    private void hideIndex() throws Exception {
        put("morphe_patch_fix_hide_crash", true);
        onMain(() -> {
            Object fragment = type("h13").getConstructor().newInstance();
            Class<?> modelType = type("com.rubenmayayo.reddit.models.reddit.SubmissionModel");
            Object first = modelType.getConstructor().newInstance();
            Object second = modelType.getConstructor().newInstance();
            field(first, "b").set(first, "fixture_first");
            field(second, "b").set(second, "fixture_second");
            ArrayList<Object> models = new ArrayList<>(List.of(first, second));
            field(fragment, "c").set(fragment, models);
            Class<?> listener = type("com.rubenmayayo.reddit.ui.fragments.n$b");
            int[] calls = {0};
            Object callback = java.lang.reflect.Proxy.newProxyInstance(loader, new Class<?>[]{listener},
                    (proxy, method, args) -> {
                        if (method.getName().equals("o0")) {
                            calls[0]++;
                            models.remove(args[1]);
                        }
                        if (method.getReturnType() == boolean.class) return false;
                        if (method.getReturnType() == int.class) return 0;
                        return null;
                    });
            field(fragment, "a").set(fragment, callback);
            Method hide = type("com.rubenmayayo.reddit.ui.fragments.SubmissionRecyclerViewFragment")
                    .getMethod("o0", modelType);
            hide.invoke(fragment, first);
            check(calls[0] == 1 && models.size() == 1 && models.get(0) == second,
                    "Native Hide removed the row at a stale position after its synthetic callback");
            label("Happy: callback removed first row; native Hide preserved unrelated second row");
            hide.invoke(fragment, first);
            check(models.size() == 1 && models.get(0) == second, "Missing hidden row removed a sibling");
            Method action = fragment.getClass().getMethod("W0", int.class);
            action.invoke(fragment, -1);
            action.invoke(fragment, models.size());
            label("Sad/edge: missing row, negative index and index=size do not crash");
            models.clear();
            action.invoke(fragment, 0);
            hide.invoke(fragment, first);
            check(models.isEmpty(), "Empty native feed gained or removed an unrelated row");
            models.add(first);
            hide.invoke(fragment, first);
            hide.invoke(fragment, first);
            check(models.isEmpty(), "Single native row was not safely removed exactly once");
            Object third = modelType.getConstructor().newInstance();
            field(third, "b").set(third, "fixture_third");
            models.addAll(List.of(first, second, third));
            hide.invoke(fragment, first); hide.invoke(fragment, second);
            check(models.equals(List.of(third)), "Rapid native removals lost an unrelated row");
            Object replacement = modelType.getConstructor().newInstance();
            field(replacement, "b").set(replacement, "fixture_after_refresh");
            ArrayList<Object> refreshed = new ArrayList<>(List.of(replacement));
            Object refreshCallback = java.lang.reflect.Proxy.newProxyInstance(loader, new Class<?>[]{listener},
                    (proxy, method, values) -> {
                        if (method.getName().equals("o0")) field(fragment, "c").set(fragment, refreshed);
                        return method.getReturnType() == boolean.class ? false
                                : method.getReturnType() == int.class ? 0 : null;
                    });
            field(fragment, "a").set(fragment, refreshCallback);
            hide.invoke(fragment, third);
            check(field(fragment, "c").get(fragment) == refreshed && refreshed.equals(List.of(replacement)),
                    "Late native Hide callback altered the replacement feed after refresh");
            label("Empty/single/repeated/rapid removals and callback-after-refresh all preserve native row identity");
            label("Callback is synthetic: no /api/hide request or live Reddit mutation");
            return null;
        });
    }

    private void markdown() throws Exception {
        String input = "<p>[Example member](<a href=\"/u/example_member\">u/example_member</a>)"
                + " and <a href=\"https://example.com/a_b\">ordinary link</a></p>";
        put("morphe_patch_fix_broken_markdown_links", true);
        onMain(() -> {
            TextView rendered = nativeText(input);
            check(!rendered.getText().toString().contains("[Example"), "Malformed brackets remained");
            android.text.Spanned spans = (android.text.Spanned) rendered.getText();
            boolean correct = false;
            for (android.text.style.URLSpan span : spans.getSpans(0, spans.length(), android.text.style.URLSpan.class)) {
                if (span.getURL().equals("https://www.reddit.com/u/example_member")) correct = true;
            }
            check(correct, "Repaired native user span has wrong URL");
            label("Happy: repaired native label and Reddit URL span");
            return null;
        });
        pause(1500);
        put("morphe_patch_fix_broken_markdown_links", false);
        onMain(() -> {
            check(nativeText(input).getText().toString().contains("[Example"), "Disabled renderer did not retain stock text");
            label("Sad: disabled switch restores native malformed text");
            return null;
        });
        put("morphe_patch_fix_broken_markdown_links", true);
        onMain(() -> {
            TextView code = nativeText("<pre><code>[Example](u/example)</code></pre>");
            check(code.getText().toString().contains("[Example]"), "Code example was rewritten");
            label("Edge: code examples preserved");
            return null;
        });
    }

    private TextView nativeText(String html) throws Exception {
        TextView view = (TextView) type("com.rubenmayayo.reddit.ui.customviews.LinkTextView")
                .getConstructor(Context.class).newInstance(activity);
        view.setTextColor(Color.BLACK);
        view.setTextSize(18);
        view.getClass().getMethod("setTextHtmlParsed", String.class).invoke(view, html);
        rows.addView(view);
        return view;
    }

    private void collapse() throws Exception {
        put("morphe_patch_remember_collapsed_comments", true);
        put("pref_comments_full_collapse", false);
        Class<?> fixture = Class.forName("app.patcheddit.fixture.BoostCommentCollapseDeviceTest$ThreadFixture");
        var constructor = fixture.getDeclaredConstructor(ClassLoader.class);
        constructor.setAccessible(true);
        Method collapse = fixture.getDeclaredMethod("collapse", char.class);
        Method expand = fixture.getDeclaredMethod("expand", char.class);
        Method expect = fixture.getDeclaredMethod("expectVisible", String.class);
        for (Method method : new Method[]{collapse, expand, expect}) method.setAccessible(true);
        Object tree = onMain(() -> constructor.newInstance(loader));
        onMain(() -> { expect.invoke(tree, "ABCDMEFG"); label("Initial native visible rows: A B C D M E F G"); return null; });
        onMain(() -> {
            collapse.invoke(tree, 'C'); collapse.invoke(tree, 'B'); collapse.invoke(tree, 'A');
            expect.invoke(tree, "AG"); label("Collapse C, then B, then A → native rows A G");
            return null;
        });
        pause(2000);
        onMain(() -> {
            expand.invoke(tree, 'A'); expect.invoke(tree, "ABEFG");
            label("Reopen A → A B E F G (B remains collapsed)");
            return null;
        });
        pause(2000);
        put("morphe_patch_remember_collapsed_comments", false);
        onMain(() -> {
            Object stock = constructor.newInstance(loader);
            collapse.invoke(stock, 'B'); collapse.invoke(stock, 'A'); expand.invoke(stock, 'A');
            expect.invoke(stock, "ABCDMEFG");
            label("Disabled patch → stock reopening expands descendants");
            label("Rows above come from native fragment/adapter operations, not saved Reddit comments");
            return null;
        });
        Class.forName("app.patcheddit.fixture.BoostCommentCollapseDeviceTest")
                .getMethod("run", Context.class, Bundle.class).invoke(null, context, new Bundle());
        onMain(() -> {
            label("Universal content filtering: native initial and Load more hooks collapsed matching branches; sibling/expansion preserved");
            label("Hide mode pruned the matching native branch; both collapse styles passed");
            return null;
        });
        pause(2500);
    }

    private Object profileTabsObject() throws Exception {
        Object tabs = type("com.rubenmayayo.reddit.ui.profile.UserActivity").getConstructor().newInstance();
        field(tabs, "S").set(tabs, new String[]{"overview", "friends", "gilded", "comments", "submitted"});
        field(tabs, "R").set(tabs, new String[]{"Overview", "Friends", "Gilded", "Comments", "Submitted"});
        field(tabs, "U").setByte(tabs, (byte) 5);
        return tabs;
    }

    private void profileTabs() throws Exception {
        put("morphe_patch_remove_obsolete_profile_tabs", true);
        Method remove = type(E + "RemoveObsoleteProfileTabsPatch").getMethod("removeObsoleteTabs", Object.class);
        Object tabs = onMain(this::profileTabsObject);
        remove.invoke(null, tabs);
        check(java.util.Arrays.equals((String[]) field(tabs, "S").get(tabs),
                new String[]{"overview", "comments", "submitted"}) && field(tabs, "U").getByte(tabs) == 3,
                "Obsolete profile routes were retained or supported tabs lost");
        onMain(() -> { label("Happy: actual native UserActivity profile arrays: "
                + String.join(" · ", (String[]) field(tabs, "R").get(tabs))); return null; });
        remove.invoke(null, tabs);
        check(field(tabs, "U").getByte(tabs) == 3
                && ((String[]) field(tabs, "S").get(tabs)).length == ((String[]) field(tabs, "R").get(tabs)).length,
                "Repeated filtering changed aligned native tab arrays");
        put("morphe_patch_remove_obsolete_profile_tabs", false);
        Object stock = onMain(this::profileTabsObject);
        remove.invoke(null, stock);
        check(field(stock, "U").getByte(stock) == 5, "Disabled profile cleanup changed routes");
        onMain(() -> {
            label("Disabled: " + String.join(" · ", (String[]) field(stock, "R").get(stock)));
            label("Edge: repeated filtering remains stable; no account/profile lookup performed");
            return null;
        });
    }

    private void threadColors() throws Exception {
        put("morphe_patch_repeat_boost_thread_level_colors", true);
        int[] palette = {Color.TRANSPARENT, Color.RED, Color.GREEN, Color.BLUE};
        for (int depth : new int[]{0, 1, 2, 3, 4, 12, 13}) {
            int actual = onMain(() -> drawIndent(depth, palette));
            if (depth > 0) check(actual == palette[(depth - 1) % 3 + 1], "Native deep color did not repeat");
            pause(500);
        }
        put("morphe_patch_repeat_boost_thread_level_colors", false);
        int stock = onMain(() -> drawIndent(13, palette));
        check(stock != palette[1], "Disabled native deep-color lookup still repeated");
        put("morphe_patch_repeat_boost_thread_level_colors", true);
        onMain(() -> {
            drawIndent(20, new int[]{});
            for (int i = 0; i < rows.getChildCount(); i++) rows.getChildAt(i).invalidate();
            label("Edge: empty palette draws safely without division by zero");
            return null;
        });
    }

    private int drawIndent(int depth, int[] palette) throws Exception {
        View view = (View) type("com.rubenmayayo.reddit.ui.customviews.IndentView")
                .getConstructor(Context.class, AttributeSet.class).newInstance(activity, null);
        view.getClass().getMethod("setColors", int[].class).invoke(view, (Object) palette);
        view.getClass().getMethod("setIndentLevel", int.class).invoke(view, depth);
        field(view, "B").setInt(view, 1);
        view.measure(View.MeasureSpec.makeMeasureSpec(900, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(48, View.MeasureSpec.EXACTLY));
        int width = Math.max(1, view.getMeasuredWidth());
        view.layout(0, 0, width, 48);
        android.graphics.Bitmap image = android.graphics.Bitmap.createBitmap(width, 48, android.graphics.Bitmap.Config.ARGB_8888);
        int right = -1, color = 0;
        try {
            view.draw(new android.graphics.Canvas(image));
            for (int x = 0; x < width; x++) for (int y = 0; y < 48; y++) {
                int pixel = image.getPixel(x, y);
                if (pixel == Color.RED || pixel == Color.GREEN || pixel == Color.BLUE) {
                    if (x >= right) { right = x; color = pixel; }
                }
            }
        } finally {
            image.recycle();
        }
        label("Native thread depth " + depth + "; sampled color #" + Integer.toHexString(color));
        rows.addView(view, new LinearLayout.LayoutParams(width, 48));
        return color;
    }

    private void settingsUi() throws Exception {
        android.preference.PreferenceActivity root = (android.preference.PreferenceActivity)
                PatchedditInstrumentation.instance.startActivitySync(new Intent()
                        .setClassName(context, "app.morphe.extension.shared.settings.MorpheSettingsActivity")
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try {
            onMain(() -> {
                check(root.getPreferenceScreen().getPreferenceCount() >= 8, "Patcheddit settings sections missing");
                check(root.findPreference("morphe_about") != null, "About entry missing");
                return null;
            });
            pause(2500);
            for (String section : new String[]{"morphe_category_feed", "morphe_category_navigation",
                    "morphe_category_links", "morphe_category_ads_tracking"}) {
                Intent intent = onMain(() -> {
                    android.preference.Preference entry = root.findPreference(section);
                    check(entry != null && entry.getIntent() != null, "Settings section has no navigation intent");
                    return new Intent(entry.getIntent()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                });
                android.preference.PreferenceActivity opened = (android.preference.PreferenceActivity)
                        PatchedditInstrumentation.instance.startActivitySync(intent);
                check(onMain(() -> opened.getPreferenceScreen().getPreferenceCount() > 0),
                        "Settings section is empty");
                pause(2000);
                onMain(() -> { opened.finish(); return null; });
            }
            onMain(() -> {
                android.preference.Preference about = root.findPreference("morphe_about");
                check(about.getOnPreferenceClickListener().onPreferenceClick(about), "About did not open");
                return null;
            });
            pause(2500);
            onMain(() -> {
                View credits = textInWindows(root.getString(root.getResources().getIdentifier(
                        "morphe_about_credits", "string", context.getPackageName())));
                check(credits != null && clickPublicRow(credits), "About Credits action missing");
                return null;
            });
            pause(2500);
            onMain(() -> {
                View licenses = textInWindows(root.getString(root.getResources().getIdentifier(
                        "morphe_about_licenses", "string", context.getPackageName())));
                check(licenses != null && clickPublicRow(licenses), "Offline license notices action missing");
                return null;
            });
            pause(2500);
        } finally {
            onMain(() -> { root.finish(); return null; });
        }
        onMain(() -> { label("Actual native root, public settings categories, About, Credits and licenses opened; sensitive screens not opened"); return null; });
    }

    private void crashlytics() throws Exception {
        android.content.pm.PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(),
                android.content.pm.PackageManager.GET_SERVICES | android.content.pm.PackageManager.GET_META_DATA);
        int components = 0;
        boolean found = false;
        for (android.content.pm.ServiceInfo service : info.services) {
            if (!service.name.equals("com.google.firebase.components.ComponentDiscoveryService")) continue;
            found = true;
            if (service.metaData == null) continue;
            for (String key : service.metaData.keySet()) {
                check(!key.contains("CrashlyticsRegistrar"), "Installed app still registers Crashlytics");
                if (key.startsWith("com.google.firebase.components:")) components++;
            }
        }
        check(found && components > 0, "Other Firebase discovery components were removed");
        int retained = components;
        onMain(() -> {
            label("Installed-package metadata: Crashlytics registrar absent");
            label("Other Firebase component registrations retained: " + retained);
            label("Native cold startup also passed in the Home/navigation suites");
            label("This does not infer a complete network-traffic capture from a video");
            return null;
        });
    }

    public static final class PublicSearchFacade extends Activity {
        private final Activity base;
        public final EditText searchEditText;
        PublicSearchFacade(Activity base) {
            this.base = base;
            attachBaseContext(base);
            searchEditText = new EditText(base);
            searchEditText.setShowSoftInputOnFocus(false);
        }
        @Override public String getPackageName() { return base.getPackageName(); }
        @Override public android.content.res.Resources getResources() { return base.getResources(); }
        @Override public SharedPreferences getSharedPreferences(String name, int mode) { return base.getSharedPreferences(name, mode); }
        @Override public Context getApplicationContext() { return base.getApplicationContext(); }
        @Override public Object getSystemService(String name) { return base.getSystemService(name); }
        @Override public <T extends View> T findViewById(int id) { return base.findViewById(id); }
        @Override public android.content.pm.ApplicationInfo getApplicationInfo() { return base.getApplicationInfo(); }
        @Override public ClassLoader getClassLoader() { return base.getClassLoader(); }
        @Override public android.os.Looper getMainLooper() { return base.getMainLooper(); }
        @Override public boolean isDeviceProtectedStorage() { return base.isDeviceProtectedStorage(); }
        @Override public android.content.res.Resources.Theme getTheme() { return base.getTheme(); }
    }

    private void discovery() throws Exception {
        put("morphe_patch_boost_search_default_discovery", true);
        put("morphe_boost_search_show_active_subreddits", true);
        ensureSession();
        Class<?> helper = type(E + "search.SearchExploreRows");
        Method fetch = helper.getDeclaredMethod("fetchActiveRows");
        fetch.setAccessible(true);
        Object result = live(fetch, null);
        List<?> fetched = (List<?>) field(result, "rows").get(result);
        List<?> entries = (List<?>) field(result, "entries").get(result);
        check(!fetched.isEmpty() && fetched.size() <= 10, "Native active-community fetch returned no bounded discovery rows");
        onMain(() -> {
            label("Actual public active-community fetch: " + fetched.size() + " native search-row models");
            for (Object entry : entries) label("r/" + field(entry, "name").get(entry));
            return null;
        });
        PublicSearchFacade facade = onMain(() -> new PublicSearchFacade(activity));
        Field cached = helper.getDeclaredField("cachedRows");
        Field inflight = helper.getDeclaredField("inFlight");
        cached.setAccessible(true); inflight.setAccessible(true);
        Object previous = cached.get(null), previousFlight = inflight.get(null);
        Object caller = type(E + "navigation.BoostNativeListings").getMethod("searchHeader", String.class)
                .invoke(null, "Active subreddits");
        ArrayList<Object> models = new ArrayList<>(List.of(caller));
        Method append = helper.getMethod("appendOrRefresh", Activity.class, ArrayList.class);
        try {
            cached.set(null, fetched); inflight.setBoolean(null, true);
            onMain(() -> { append.invoke(null, facade, models); return null; });
            int size = models.size();
            check(size == fetched.size() + 2 && models.stream().anyMatch(x -> x == caller),
                    "Discovery replaced the caller's equal-looking section header");
            onMain(() -> { append.invoke(null, facade, models); return null; });
            check(models.size() == size && models.stream().anyMatch(x -> x == caller), "Discovery duplicated inserted rows");
            onMain(() -> {
                facade.searchEditText.setText("public synthetic query");
                ArrayList<Object> searching = new ArrayList<>(List.of(caller));
                append.invoke(null, facade, searching);
                check(searching.size() == 1, "Nonempty search received default-discovery rows");
                facade.searchEditText.setText("");
                return null;
            });
            put("morphe_boost_search_show_active_subreddits", false);
            onMain(() -> { append.invoke(null, facade, models); return null; });
            check(models.size() == 1 && models.get(0) == caller, "Disabling discovery removed caller-owned rows");
            onMain(() -> { label("Disabled/nonempty/repeat edges passed using owned activity facade and native row models; no private search history opened"); return null; });
        } finally {
            cached.set(null, previous); inflight.set(null, previousFlight);
        }
    }

    private void random() throws Exception {
        put("morphe_patch_fix_random_subreddit", true);
        Class<?> helper = type("app.morphe.extension.shared.fixes.feed.RandomSubreddit");
        Class<?> resolver = type(helper.getName() + "$Resolver");
        Class<?> transport = type(helper.getName() + "$Transport");
        var constructor = resolver.getDeclaredConstructor(java.util.Random.class);
        constructor.setAccessible(true);
        Method rewrite = resolver.getDeclaredMethod("rewrite", java.net.URI.class, String.class, String.class,
                boolean.class, boolean.class, transport);
        rewrite.setAccessible(true);
        java.net.URI original = java.net.URI.create("https://oauth.reddit.com/r/random/new.json?limit=1");
        for (boolean rand : new boolean[]{true, false}) {
            List<String> routes = new ArrayList<>();
            Object fetch = java.lang.reflect.Proxy.newProxyInstance(loader, new Class<?>[]{transport},
                    (proxy, method, args) -> {
                        java.net.URI uri = (java.net.URI) args[0];
                        routes.add(uri.getHost() + uri.getPath());
                        if (uri.getHost().equals("api.redditrand.com")) {
                            check(args[1] == null && uri.getQuery().equals("nsfw=false"), "Random provider received auth or mature request");
                            return "{\"url\":\"/r/FixtureRand/\"}";
                        }
                        check("Bearer synthetic-random-only".equals(args[1]), "Reddit lookup lost synthetic auth");
                        String name = rand ? "FixtureRand" : "FixtureSearch";
                        String community = "{\"display_name\":\"" + name + "\",\"subreddit_type\":\"public\",\"over18\":false,\"subscribers\":500}";
                        return uri.getPath().equals("/subreddits/search.json")
                                ? "{\"data\":{\"children\":[{\"kind\":\"t5\",\"data\":" + community + "}]}}"
                                : "{\"data\":" + community + "}";
                    });
            java.net.URI actual = (java.net.URI) rewrite.invoke(constructor.newInstance(new java.util.Random(1)),
                    original, "Bearer synthetic-random-only", "fixture-agent", rand, false, fetch);
            check(actual.toString().equals("https://oauth.reddit.com/r/" + (rand ? "FixtureRand" : "FixtureSearch")
                    + "/new.json?limit=1"), "Wrong Random route or lost query/sort");
            onMain(() -> { label((rand ? "RedditRand" : "Reddit search") + " → " + actual); return null; });
            pause(1500);
        }
        int[] calls = {0};
        Object unavailable = java.lang.reflect.Proxy.newProxyInstance(loader, new Class<?>[]{transport},
                (proxy, method, args) -> { calls[0]++; throw new java.io.IOException("Synthetic lookup failure"); });
        try {
            rewrite.invoke(constructor.newInstance(new java.util.Random(1)), original,
                    null, "fixture", true, false, unavailable);
            throw new AssertionError("Failed Random lookup returned a retired-feed route");
        } catch (java.lang.reflect.InvocationTargetException expected) {
            check(expected.getCause() instanceof java.io.IOException && calls[0] <= 4, "Random failure was not bounded");
        }
        int[] limitedCalls = {0};
        Object limited = java.lang.reflect.Proxy.newProxyInstance(loader, new Class<?>[]{transport},
                (proxy, method, args) -> { limitedCalls[0]++; throw new java.io.IOException("Owned provider HTTP 429"); });
        try {
            rewrite.invoke(constructor.newInstance(new java.util.Random(1)), original,
                    null, "fixture", true, false, limited);
            throw new AssertionError("Rate-limited Random provider returned a retired-feed target");
        } catch (java.lang.reflect.InvocationTargetException expected) {
            check(expected.getCause() instanceof java.io.IOException && limitedCalls[0] <= 4,
                    "Native resolver did not bound its HTTP429 transport failure");
        }
        for (String invalid : new String[]{"", "{", "{}", "{\"data\":{\"children\":[]}}"}) {
            int[] attempts = {0};
            Object empty = java.lang.reflect.Proxy.newProxyInstance(loader, new Class<?>[]{transport},
                    (proxy, method, args) -> { attempts[0]++; return invalid; });
            try {
                rewrite.invoke(constructor.newInstance(new java.util.Random(1)), original,
                        null, "fixture", true, false, empty);
                throw new AssertionError("Invalid Random provider returned a retired-feed route");
            } catch (java.lang.reflect.InvocationTargetException expected) {
                check(attempts[0] <= 8 && (expected.getCause() instanceof java.io.IOException
                                || expected.getCause() instanceof org.json.JSONException),
                        "Empty/malformed Random provider did not fail within its bounded request budget");
            }
        }
        calls[0] = 0;
        try {
            rewrite.invoke(constructor.newInstance(new java.util.Random(1)),
                    java.net.URI.create("https://oauth.reddit.com/r/randnsfw/new.json"),
                    null, "fixture", true, true, unavailable);
            throw new AssertionError("Isolated locked Random NSFW route was accepted");
        } catch (java.lang.reflect.InvocationTargetException expected) {
            check(calls[0] == 0, "Isolated mature lock still sent a provider lookup");
        }
        Object interceptor = type("app.morphe.extension.shared.fixes.feed.RandomSubredditInterceptor")
                .getConstructor().newInstance();
        check((Boolean) interceptor.getClass().getMethod("isPatchIncluded").invoke(interceptor),
                "Random patch inclusion gate is not enabled");
        put("morphe_patch_fix_random_subreddit", false);
        check(!(Boolean) interceptor.getClass().getMethod("isPatchIncluded").invoke(interceptor),
                "Disabled Random gate stayed enabled");
        onMain(() -> {
            label("Sad/edge: bounded lookup failure never returns retired Random; isolated locked-NSFW route sends no lookup");
            label("No native session, HTTPS factory, real lock, or real account was replaced");
            return null;
        });
    }

    private void sidebar() throws Exception {
        put("morphe_patch_restore_boost_sidebar_trending_today", true);
        ensureSession();
        Object result = live(type(E + "sidebar.SidebarTrendingPosts").getMethod("load"), null);
        check(result instanceof List<?> && !((List<?>) result).isEmpty(), "Sidebar loader returned no restored public rows");
        List<?> list = (List<?>) result;
        onMain(() -> {
            label("Actual native-first/fallback trending loader returned " + list.size() + " public groups");
            for (int i = 0; i < Math.min(list.size(), 8); i++) {
                List<?> posts = (List<?>) type(E + "navigation.BoostNativeListings")
                        .getMethod("trendingSubmissions", Object.class).invoke(null, list.get(i));
                check(!posts.isEmpty(), "Restored trending group contains no posts");
                label("Public trending group " + (i + 1) + ": " + posts.size() + " native submission models");
            }
            label("No private subscription list, post body, account identifier, or credential shown");
            return null;
        });
    }

    private void ensureSession() throws Exception {
        Class<?> session = type("nd2");
        onMain(() -> { session.getMethod("D").invoke(null); return null; });
        live(session.getMethod("b"), fieldStatic(session, "r").get(null));
    }
    private static Object live(Method method, Object target, Object... args) throws Exception {
        try { return method.invoke(target, args); }
        catch (java.lang.reflect.InvocationTargetException failure) {
            Throwable root = failure.getCause();
            while (root.getCause() != null) root = root.getCause();
            throw new AssertionError("Public native fetch failed: " + root.getClass().getName() + " (private details withheld)");
        }
    }
    private static Field fieldStatic(Class<?> owner, String name) throws Exception {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }
    private View textInWindows(String text) throws Exception {
        Class<?> manager = Class.forName("android.view.WindowManagerGlobal");
        Object global = manager.getMethod("getInstance").invoke(null);
        List<?> roots = (List<?>) field(global, "mViews").get(global);
        for (int i = roots.size() - 1; i >= 0; i--) {
            View result = textInView((View) roots.get(i), text);
            if (result != null) return result;
        }
        return null;
    }
    private static View textInView(View root, String text) {
        if (root instanceof TextView && text.contentEquals(((TextView) root).getText())) return root;
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) {
                View result = textInView(group.getChildAt(i), text);
                if (result != null) return result;
            }
        }
        return null;
    }
    private static boolean clickPublicRow(View view) {
        while (view != null && !view.hasOnClickListeners()) {
            view = view.getParent() instanceof View ? (View) view.getParent() : null;
        }
        return view != null && view.performClick();
    }

    private void put(String key, Object value) {
        if (!original.containsKey(key)) original.put(key, prefs.getAll().get(key));
        SharedPreferences.Editor edit = prefs.edit();
        if (value instanceof Boolean) edit.putBoolean(key, (Boolean) value);
        else if (value instanceof Integer) edit.putInt(key, (Integer) value);
        else edit.putString(key, (String) value);
        check(edit.commit(), "Could not set fixture option");
    }

    private Class<?> type(String name) throws Exception { return loader.loadClass(name); }
    private static boolean loadedImage(View view) {
        if (view == null) return false;
        if (view instanceof android.widget.ImageView
                && "Editor image preview".contentEquals(view.getContentDescription() == null ? "" : view.getContentDescription())
                && ((android.widget.ImageView) view).getDrawable() instanceof android.graphics.drawable.BitmapDrawable) {
            android.graphics.Bitmap image = ((android.graphics.drawable.BitmapDrawable)
                    ((android.widget.ImageView) view).getDrawable()).getBitmap();
            return image.getPixel(image.getWidth() / 2, image.getHeight() / 2) == Color.RED;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) if (loadedImage(group.getChildAt(i))) return true;
        }
        return false;
    }
    private View dialogView(int id) throws Exception {
        Class<?> manager = Class.forName("android.view.WindowManagerGlobal");
        Object global = manager.getMethod("getInstance").invoke(null);
        List<?> roots = (List<?>) field(global, "mViews").get(global);
        for (int i = roots.size() - 1; i >= 0; i--) {
            View view = ((View) roots.get(i)).findViewById(id);
            if (view != null) return view;
        }
        return null;
    }
    private void hideDialogKeyboard() throws Exception {
        View button = dialogView(android.R.id.button1);
        if (button == null) return;
        setNoKeyboard(button.getRootView());
        ((android.view.inputmethod.InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE))
                .hideSoftInputFromWindow(button.getWindowToken(), 0);
    }
    private static void setNoKeyboard(View view) {
        if (view instanceof EditText) ((EditText) view).setShowSoftInputOnFocus(false);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) setNoKeyboard(group.getChildAt(i));
        }
    }
    private View openMenu(String url) throws Exception {
        type("k32").getMethod("a", Context.class, String.class).invoke(null, activity, url);
        Class<?> manager = Class.forName("android.view.WindowManagerGlobal");
        Object global = manager.getMethod("getInstance").invoke(null);
        List<?> roots = (List<?>) field(global, "mViews").get(global);
        for (int i = roots.size() - 1; i >= 0; i--) {
            View menu = findMenu((View) roots.get(i));
            if (menu == null) continue;
            Object callback = field(menu, "c").get(menu);
            Object owner = field(callback, "a").get(callback);
            dialogs.add((android.app.Dialog) field(owner, "b").get(owner));
            return menu;
        }
        throw new AssertionError("Native link menu did not open");
    }
    private static View findMenu(View view) {
        if (view.getClass().getName().equals("com.rubenmayayo.reddit.ui.customviews.menu.MenuView")) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View result = findMenu(group.getChildAt(i));
                if (result != null) return result;
            }
        }
        return null;
    }
    private static Field field(Object owner, String name) throws Exception {
        for (Class<?> type = owner.getClass(); type != null; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException ignored) {
            }
        }
        throw new NoSuchFieldException(name);
    }
    private TextView label(String value) {
        TextView text = new TextView(activity);
        text.setText(value);
        text.setTextColor(Color.BLACK);
        text.setTextSize(17);
        text.setPadding(8, 8, 8, 12);
        rows.addView(text);
        return text;
    }
    private void pause(long duration) throws InterruptedException { if (record) Thread.sleep(duration); }
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    private static <T> T onMain(Callable<T> work) throws Exception {
        FutureTask<T> task = new FutureTask<>(work);
        PatchedditInstrumentation.instance.runOnMainSync(task);
        return task.get(20, TimeUnit.SECONDS);
    }
}

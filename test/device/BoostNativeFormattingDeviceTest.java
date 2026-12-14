/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */
package app.patcheddit.fixture;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.os.Bundle;
import android.text.Spanned;
import android.text.style.TypefaceSpan;
import android.text.style.URLSpan;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Enabled/disabled native feed binding, native parsed bodies and native JSON URL repair. */
public final class BoostNativeFormattingDeviceTest {
    public static void run(Context context, Bundle args) throws Exception {
        try (BoostNativeUiSupport scope = new BoostNativeUiSupport(context, args, "13-16-18-native-formatting")) {
            List<String> failures = new ArrayList<>();
            Activity activity = scope.publicHost("Actual native feed previews and parsed text bodies\n"
                    + "Fenced/indented/multiline/HTML/monospace and encoded links · enabled/disabled");
            scope.recordingReady();
            scope.preferences.edit().putBoolean("morphe_boost_reddit_undelete_enabled", false).commit();
            String fence = "<p>```java</p><p>int first = 1;<br>int second = 2;<br>return first &lt; second;</p><p>```</p>";
            for (boolean enabled : new boolean[]{true, false}) {
                scope.preferences.edit().putBoolean("morphe_patch_fix_boost_code_block_rendering", enabled).commit();
                LinearLayout rows = page(activity, "Native feed binder · code-block patch " + enabled);
                JSONObject data = BoostHistorySwipeDeviceTest.post("zpfmt01")
                        .put("title", "Native feed code preview").put("selftext_html", fence)
                        .put("selftext", "```java\nint first = 1;\nint second = 2;\nreturn first < second;\n```");
                BoostNativeModelViews.Bound bound = BoostNativeUiSupport.onMain(() ->
                        BoostNativeModelViews.bind(scope, activity, rows, BoostNativeModelViews.parse(scope, data, false),
                                false, true));
                TextView preview = (TextView) BoostNativeUiSupport.field(bound.holder.getClass(), "selfPreviewTv").get(bound.holder);
                BoostNativeUiSupport.check(preview != null && preview.getText().length() > 0,
                        "Actual patched feed preview path was not reached");
                if (enabled) {
                    BoostNativeUiSupport.check(!preview.getText().toString().contains("```")
                                    && preview.getText().toString().contains("return first < second;"),
                            "Enabled actual feed binder retained malformed fenced code");
                    JSONObject canonicalData = new JSONObject(data.toString()).put("selftext_html",
                            "<pre><code>int first = 1;<br>int second = 2;<br>return first &lt; second;</code></pre>");
                    BoostNativeModelViews.Bound canonical = BoostNativeUiSupport.onMain(() ->
                            BoostNativeModelViews.bind(scope, activity, rows,
                                    BoostNativeModelViews.parse(scope, canonicalData, false), false, true));
                    TextView expected = (TextView) BoostNativeUiSupport.field(canonical.holder.getClass(), "selfPreviewTv")
                            .get(canonical.holder);
                    scope.event("native-code-preview-comparison actual="
                            + JSONObject.quote(preview.getText().toString()) + " canonical="
                            + JSONObject.quote(expected.getText().toString()));
                    if (!preview.getText().toString().strip().equals(expected.getText().toString().strip())
                            || monospace(preview) != monospace(expected)) {
                        failures.add("Repaired feed preview differs from native canonical code rendering");
                    }
                    scope.event("native-feed-canonical-code-match monospace=" + monospace(preview)
                            + " spans=" + spanClasses(preview));
                } else {
                    BoostNativeUiSupport.check(preview.getText().toString().contains("```"),
                            "Disabled actual feed binder did not retain stock fenced markers");
                }
                scope.event("actual-native-feed-code-binder enabled=" + enabled);
                if (scope.record) Thread.sleep(2500);
            }
            scope.preferences.edit().putBoolean("morphe_patch_fix_boost_code_block_rendering", true).commit();
            LinearLayout rows = page(activity, "Native parsed code bodies · real line breaks and escaped HTML");
            List<String> html = List.of(
                    "<pre><code>first &lt; second;\n\nlast &amp; value;</code></pre>",
                    "<p><code>indented first</code><br/><code>indented second</code></p>",
                    "<p>ordinary <code>inline_code</code> prose</p>",
                    "<p>```text</p><p>escaped &lt;T&gt;<br>second line</p><p>```</p>");
            List<View> codeBodies = new ArrayList<>();
            for (String input : html) {
                JSONObject comment = BoostHistorySwipeDeviceTest.comment("zpfmt01").getJSONObject("data")
                        .put("body", "Controlled native code body").put("body_html", input);
                BoostNativeModelViews.Bound bound = BoostNativeUiSupport.onMain(() ->
                        BoostNativeModelViews.bind(scope, activity, rows, BoostNativeModelViews.parse(scope, comment, true), true, false));
                View body = bound.root;
                codeBodies.add(body);
                BoostNativeUiSupport.check(allText(body).length() > 0, "Native code body rendered empty");
                if (!monospaceTree(body)) {
                    failures.add("Actual native comment code body lacks monospace: " + input);
                    scope.event("FAIL-native-comment-code-body spans=" + textSpanClasses(body));
                }
                BoostNativeUiSupport.check(!allText(body).contains("&lt;"), "Native body displayed escaped entity literally");
            }
            BoostNativeUiSupport.check(allText(codeBodies.get(0)).contains("\n"), "Native multiline body collapsed every newline");
            scope.event("native-code-multiline-indented-inline-escaped-html-rendered");
            if (scope.record) Thread.sleep(3000);
            String malformed = "<p>[Member](<a href=\"/u/example_member\">u/example_member</a>) and "
                    + "[Community](<a href=\"/r/Example_Sub\">r/Example_Sub</a>)</p>";
            for (boolean enabled : new boolean[]{true, false}) {
                scope.preferences.edit().putBoolean("morphe_patch_fix_broken_markdown_links", enabled).commit();
                LinearLayout links = page(activity, "Native user/community links · patch " + enabled);
                TextView body = BoostNativeUiSupport.onMain(() -> nativeBody(scope, activity, links, malformed));
                if (enabled) {
                    BoostNativeUiSupport.check(hasUrl(body, "https://www.reddit.com/u/example_member")
                                    && hasUrl(body, "https://www.reddit.com/r/Example_Sub"),
                            "Native repaired user/community URL spans are wrong");
                    BoostNativeUiSupport.check(!body.getText().toString().contains("[Member]"), "Native malformed label survived");
                } else BoostNativeUiSupport.check(body.getText().toString().contains("[Member]"),
                        "Disabled native markdown repair changed stock label");
                scope.event("native-user-community-markdown enabled=" + enabled);
                if (scope.record) Thread.sleep(2500);
            }
            scope.preferences.edit().putBoolean("morphe_patch_fix_broken_markdown_links", true).commit();
            LinearLayout edges = page(activity, "Native markdown edge cases · code, ordinary links, mixed case, foreign host");
            TextView literal = BoostNativeUiSupport.onMain(() -> nativeBody(scope, activity, edges,
                    "<pre><code>[Literal](<a href=\"/u/example\">u/example</a>)</code></pre>"));
            BoostNativeUiSupport.check(literal.getText().toString().contains("[Literal]"), "Monospace markdown was rewritten");
            TextView ordinary = BoostNativeUiSupport.onMain(() -> nativeBody(scope, activity, edges,
                    "<p><a href=\"https://example.com/a_b?q=x%2Fy#part\">ordinary foreign link</a></p>"));
            BoostNativeUiSupport.check(hasUrl(ordinary, "https://example.com/a_b?q=x%2Fy#part"),
                    "Unrelated host/query/fragment changed");
            TextView mixed = BoostNativeUiSupport.onMain(() -> nativeBody(scope, activity, edges,
                    "<p>[Member](<a href=\"/U/Example_Member\">U/Example_Member</a>)</p>"));
            BoostNativeUiSupport.check(hasUrl(mixed, "https://www.reddit.com/u/Example_Member")
                            && !mixed.getText().toString().contains("[Member]"),
                    "Mixed-case native link was not repaired to its canonical target/label");
            String nestedHtml = "<p>[outer [inner](<a href='/u/member'>u/member</a>)]</p>";
            TextView nestedOn = BoostNativeUiSupport.onMain(() -> nativeBody(scope, activity, edges, nestedHtml));
            scope.preferences.edit().putBoolean("morphe_patch_fix_broken_markdown_links", false).commit();
            TextView nestedOff = BoostNativeUiSupport.onMain(() -> nativeBody(scope, activity, edges, nestedHtml));
            BoostNativeUiSupport.check(nestedOn.getText().toString().equals(nestedOff.getText().toString())
                            && nestedOn.getText().toString().contains("[outer [inner]"),
                    "Native malformed nested label was rewritten instead of preserved");
            scope.preferences.edit().putBoolean("morphe_patch_fix_broken_markdown_links", true).commit();
            scope.event("native-markdown-monospace-nested-label-and-foreign-url-preserved-mixed-case-repaired");
            if (scope.record) Thread.sleep(2500);
            nativeEscapes(scope, activity);
            BoostNativeUiSupport.check(failures.isEmpty(), String.join("; ", failures));
        }
    }

    private static void nativeEscapes(BoostNativeUiSupport scope, Activity activity) throws Exception {
        String id = "zpfmt18";
        String raw = "https://example.com/a\\_b?q=x%2Fy#part\n`https://example.com/code\\_x`\nhttps://example.com/already%5Fencoded";
        JSONObject data = BoostHistorySwipeDeviceTest.comment("zpfmt00").getJSONObject("data")
                .put("id", id).put("name", "t1_" + id).put("body", raw)
                .put("body_html", "<p><a href=\"https://example.com/a\\_b?q=x%2Fy#part\">Controlled escaped link</a></p>"
                        + "<pre><code>https://example.com/code\\_x</code></pre>");
        String listing = BoostHistorySwipeDeviceTest.listing(new JSONArray()
                .put(new JSONObject().put("kind", "t1").put("data", data))).toString();
        scope.installReadOnlyRoutes(request -> scope.url(request).contains("/api/info")
                ? scope.response(request, 200, listing) : null);
        for (boolean enabled : new boolean[]{true, false}) {
            scope.preferences.edit().putBoolean("morphe_patch_fix_escaped_urls", enabled).commit();
            Object result = scope.loader.loadClass("net.dean.jraw.RedditClient")
                    .getMethod("get", String[].class).invoke(scope.nativeClient, (Object) new String[]{"t1_" + id});
            Object comment = ((List<?>) result).get(0);
            String body = (String) comment.getClass().getMethod("getBody").invoke(comment);
            BoostNativeUiSupport.check(body.contains(enabled ? "/a_b" : "/a\\_b"), "Native JSON escaped-URL enabled/off path wrong");
            BoostNativeUiSupport.check(body.contains("code\\_x") && body.contains("already%5Fencoded"),
                    "Native JSON repair changed code or pre-encoded text");
            String snapshot = (String) scope.loader.loadClass("app.morphe.extension.boost.http.reddit.ArcticShiftRetry")
                    .getMethod("retryJson", Object.class).invoke(null, comment);
            JSONObject repaired = new JSONObject(snapshot);
            LinearLayout rows = page(activity, "Native JSON -> native comment body · escaped URL patch " + enabled);
            BoostNativeModelViews.Bound bound = BoostNativeUiSupport.onMain(() ->
                    BoostNativeModelViews.bind(scope, activity, rows, BoostNativeModelViews.parse(scope, repaired, true), true, false));
            if (enabled) {
                List<String> destinations = new ArrayList<>();
                android.app.Instrumentation.ActivityMonitor monitor = new android.app.Instrumentation.ActivityMonitor() {
                    @Override public android.app.Instrumentation.ActivityResult onStartActivity(android.content.Intent intent) {
                        if (intent.getData() != null) destinations.add(intent.getDataString());
                        return new android.app.Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null);
                    }
                };
                PatchedditInstrumentation.instance.addMonitor(monitor);
                try {
                    BoostNativeUiSupport.onMain(() -> {
                        BoostNativeUiSupport.check(clickUrl(bound.root, "https://example.com/a_b?q=x%2Fy#part"),
                                "Actual native comment lacks the corrected escaped URL span");
                        return null;
                    });
                    BoostNativeUiSupport.await(() -> !destinations.isEmpty(), "Actual repaired URL span did not dispatch", 8000);
                    BoostNativeUiSupport.check(destinations.get(0).equals("https://example.com/a_b?q=x%2Fy#part"),
                            "Actual native repaired URL span opened a different target");
                    scope.event("actual-native-escaped-link-span-dispatch-target-captured");
                } finally { PatchedditInstrumentation.instance.removeMonitor(monitor); }
            }
            scope.event("actual-native-json-escaped-link-and-comment-render enabled=" + enabled);
            if (scope.record) Thread.sleep(3000);
        }
    }

    private static boolean clickUrl(View root, String target) {
        if (root instanceof TextView && ((TextView) root).getText() instanceof Spanned) {
            TextView view = (TextView) root;
            Spanned text = (Spanned) view.getText();
            for (URLSpan span : text.getSpans(0, text.length(), URLSpan.class))
                if (target.equals(span.getURL())) { span.onClick(view); return true; }
        }
        if (root instanceof android.view.ViewGroup) for (int i = 0; i < ((android.view.ViewGroup) root).getChildCount(); i++)
            if (clickUrl(((android.view.ViewGroup) root).getChildAt(i), target)) return true;
        return false;
    }

    private static LinearLayout page(Activity activity, String title) throws Exception {
        return BoostNativeUiSupport.onMain(() -> {
            ScrollView scroll = new ScrollView(activity);
            LinearLayout rows = new LinearLayout(activity); rows.setOrientation(LinearLayout.VERTICAL);
            rows.setPadding(24, 80, 24, 24); rows.setBackgroundColor(Color.WHITE);
            TextView heading = new TextView(activity); heading.setText("Public fixture: 13-16-18-native-formatting\n" + title);
            heading.setTextColor(Color.BLACK); heading.setTextSize(19); rows.addView(heading);
            scroll.addView(rows); activity.setContentView(scroll); return rows;
        });
    }

    private static TextView nativeBody(BoostNativeUiSupport scope, Activity activity, LinearLayout rows, String html)
            throws Exception {
        TextView view = (TextView) scope.loader.loadClass("com.rubenmayayo.reddit.ui.customviews.LinkTextView")
                .getConstructor(Context.class).newInstance(activity);
        view.setTextColor(Color.BLACK); view.setTextSize(18);
        view.getClass().getMethod("setTextHtmlParsed", String.class).invoke(view, html);
        rows.addView(view); return view;
    }
    private static boolean monospace(TextView view) {
        if (Math.abs(view.getPaint().measureText("iiii") - view.getPaint().measureText("WWWW")) < .01f) return true;
        if (!(view.getText() instanceof Spanned)) return false;
        Spanned text = (Spanned) view.getText();
        for (TypefaceSpan span : text.getSpans(0, text.length(), TypefaceSpan.class)) {
            if ("monospace".equals(span.getFamily())) return true;
        }
        for (android.text.style.MetricAffectingSpan span : text.getSpans(0, text.length(),
                android.text.style.MetricAffectingSpan.class)) {
            android.text.TextPaint paint = new android.text.TextPaint(view.getPaint());
            span.updateMeasureState(paint);
            if (Math.abs(paint.measureText("iiii") - paint.measureText("WWWW")) < .01f) return true;
        }
        return false;
    }
    private static String spanClasses(TextView view) {
        if (!(view.getText() instanceof Spanned)) return "plain-text";
        Spanned text = (Spanned) view.getText();
        return java.util.Arrays.stream(text.getSpans(0, text.length(), Object.class))
                .map(item -> item.getClass().getName()).distinct().toList().toString();
    }
    private static boolean monospaceTree(View root) {
        if (root instanceof TextView && monospace((TextView) root)) return true;
        if (root instanceof android.view.ViewGroup) for (int i = 0; i < ((android.view.ViewGroup) root).getChildCount(); i++) {
            if (monospaceTree(((android.view.ViewGroup) root).getChildAt(i))) return true;
        }
        return false;
    }
    private static String allText(View root) {
        StringBuilder text = new StringBuilder(root instanceof TextView ? ((TextView) root).getText() : "");
        if (root instanceof android.view.ViewGroup) for (int i = 0; i < ((android.view.ViewGroup) root).getChildCount(); i++) {
            text.append('\n').append(allText(((android.view.ViewGroup) root).getChildAt(i)));
        }
        return text.toString();
    }
    private static String textSpanClasses(View root) {
        StringBuilder result = new StringBuilder();
        if (root instanceof TextView && ((TextView) root).getText().length() > 0) result.append(spanClasses((TextView) root));
        if (root instanceof android.view.ViewGroup) for (int i = 0; i < ((android.view.ViewGroup) root).getChildCount(); i++) {
            result.append(textSpanClasses(((android.view.ViewGroup) root).getChildAt(i)));
        }
        return result.toString();
    }
    private static boolean hasUrl(TextView view, String url) {
        if (!(view.getText() instanceof Spanned)) return false;
        Spanned text = (Spanned) view.getText();
        for (URLSpan span : text.getSpans(0, text.length(), URLSpan.class)) if (url.equals(span.getURL())) return true;
        return false;
    }
}

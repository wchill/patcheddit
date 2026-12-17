/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */
package app.patcheddit.fixture;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/** Physical native History -> controlled native comments; real account/auth state is never replaced. */
public final class BoostHistorySwipeDeviceTest {
    private static final String TITLE = "Controlled History inline swipe regression";
    private static final String PNG = "http://patcheddit.fixture/one.png";
    private static final String BLUE = "http://patcheddit.fixture/two.png";
    private static final String GIF = "http://patcheddit.fixture/animated.gif";

    public static void run(Context context, Bundle args) throws Exception {
        try (BoostNativeUiSupport scope = new BoostNativeUiSupport(context, args, "24-history-native-swipes")) {
            scope.isolateHistory();
            String id = "zp" + java.util.UUID.randomUUID().toString().replace("-", "").substring(0, 5);
            scope.ownedPostHistory().edit().putLong(id, System.currentTimeMillis()).commit();
            var edit = scope.preferences.edit().putBoolean("pref_swipe_back", true)
                    .putInt("pref_swipe_sensitivity_percentage", 80).putInt("pref_swipe_threshold_percentage", 35)
                    .putBoolean("pref_bottom_navigation", false)
                    .putBoolean("morphe_patch_load_all_inline_media", true)
                    .putString("pref_comments_inline_media_mode", "always")
                    .putBoolean("morphe_boost_inline_keep_urls", true)
                    .putString("morphe_inline_width_percent", "40")
                    .putBoolean("morphe_boost_imgur_undelete_enabled", false)
                    .putBoolean("morphe_boost_reddit_undelete_enabled", false)
                    .putInt("pref_saved_version", context.getPackageManager()
                            .getPackageInfo(context.getPackageName(), 0).versionCode);
            for (String key : scope.preferences.getAll().keySet()) {
                if (key.startsWith("morphe_feed_filter_") || key.startsWith("pref_filter_")) edit.remove(key);
            }
            BoostNativeUiSupport.check(edit.commit(), "Could not configure reversible native swipe fixture");
            BoostInlineMediaDeviceTest.installTransport(context);
            AtomicInteger historyRequests = new AtomicInteger(), threadRequests = new AtomicInteger();
            JSONObject post = post(id);
            String historyJson = listing(new JSONArray().put(new JSONObject().put("kind", "t3").put("data", post))).toString();
            String comments = new JSONArray().put(new JSONObject(historyJson))
                    .put(listing(new JSONArray().put(comment(id)))).toString();
            scope.installReadOnlyRoutes(request -> {
                String url = scope.url(request);
                String path = java.net.URI.create(url).getPath();
                if (path.startsWith("/by_id/") && path.contains(id)) {
                    historyRequests.incrementAndGet();
                    return scope.response(request, 200, historyJson);
                }
                if (path.startsWith("/comments/" + id)) {
                    threadRequests.incrementAndGet();
                    return scope.response(request, 200, comments);
                }
                if (path.startsWith("/api/info") && url.contains(id)) return scope.response(request, 200, historyJson);
                if (path.equals("/api/store_visits")) return scope.response(request, 200, "{}");
                return null;
            });
            Instrumentation.ActivityMonitor safeRoutes = new Instrumentation.ActivityMonitor() {
                @Override public Instrumentation.ActivityResult onStartActivity(Intent intent) {
                    if (intent.getComponent() != null
                            && intent.getComponent().getPackageName().equals(context.getPackageName())) return null;
                    return new Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null);
                }
            };
            PatchedditInstrumentation.instance.addMonitor(safeRoutes);
            try {
                Activity host = scope.publicHost("Physical native History row -> inline post -> cancelled and committed swipe\n"
                        + "Only a generated post is in scoped native History; all server mutations blocked");
                scope.recordingReady();
                BoostNativeUiSupport.onMain(() -> {
                    Class<?> model = scope.loader.loadClass("com.rubenmayayo.reddit.models.reddit.SubscriptionViewModel");
                    Object history = model.getConstructor(String.class)
                            .newInstance("_load_history_this_is_not_a_subreddit");
                    scope.loader.loadClass("xy1").getMethod("H", Context.class, model).invoke(null, host, history);
                    return null;
                });
                BoostNativeUiSupport.await(() -> scope.activity(".SubredditActivity") != null,
                        "Actual native History Activity did not open", 15000);
                Activity history = scope.activity(".SubredditActivity");
                BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() ->
                                BoostNativeUiSupport.text(history.getWindow().getDecorView(), TITLE) != null),
                        "Controlled native History row was not rendered; requests=" + historyRequests, 20000);
                scope.event("actual-native-history-row-rendered");
                if (scope.record) Thread.sleep(1800);
                for (int attempt = 0; attempt < 3; attempt++) {
                    View title = BoostNativeUiSupport.onMain(() ->
                            BoostNativeUiSupport.text(history.getWindow().getDecorView(), TITLE));
                    BoostNativeUiSupport.tap(title);
                    BoostNativeUiSupport.await(() -> scope.activity(".CommentsActivity") != null,
                            "Physical History row tap did not open native CommentsActivity", 15000);
                    Activity commentsActivity = scope.activity(".CommentsActivity");
                    BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() ->
                                    loaded(commentsActivity.getWindow().getDecorView()) >= 2),
                            "Actual post did not render decoded inline media; thread requests=" + threadRequests, 20000);
                    scope.event("actual-inline-post-loaded iteration=" + attempt);
                    View decor = commentsActivity.getWindow().getDecorView();
                    View panel = BoostNativeUiSupport.onMain(() -> findPanel(decor));
                    BoostNativeUiSupport.check(panel != null, "Native configured swipe panel absent");
                    android.widget.HorizontalScrollView table = BoostNativeUiSupport.onMain(() -> findTable(decor));
                    BoostNativeUiSupport.check(table != null, "Native wide table did not create its real horizontal scroller");
                    BoostNativeUiSupport.onMain(() -> {
                        table.scrollTo(table.getChildAt(0).getWidth(), 0);
                        return null;
                    });
                    int oldScroll = BoostNativeUiSupport.onMain(table::getScrollX);
                    BoostNativeUiSupport.check(oldScroll > 0, "Native controlled table is not wider than its viewport");
                    android.graphics.Rect tableRect = BoostNativeUiSupport.windowBounds(commentsActivity, table);
                    BoostNativeUiSupport.swipe(tableRect.left + tableRect.width() * .25f, tableRect.exactCenterY(),
                            tableRect.left + tableRect.width() * .75f, tableRect.exactCenterY(), 700, null);
                    Thread.sleep(250);
                    BoostNativeUiSupport.check(BoostNativeUiSupport.onMain(() -> table.getScrollX() < oldScroll)
                                    && !commentsActivity.isFinishing(),
                            "Physical wide-table scroll was mistaken for native post swipe-back");
                    scope.event("actual-native-horizontal-table-scroll-does-not-close-post iteration=" + attempt);
                    if (scope.record) Thread.sleep(1800);
                    float[] origin = BoostNativeUiSupport.onMain(() -> new float[]{
                            decor.getWidth() * .16f, decor.getHeight() * .64f,
                            decor.getWidth(), decor.getHeight()});
                    float[] cancelledMove = {0};
                    BoostNativeUiSupport.swipe(origin[0], origin[1], origin[0] + origin[2] * .12f,
                            origin[1], 1200, () -> {
                                try { cancelledMove[0] = BoostNativeUiSupport.onMain(() -> panelChildX(panel)); }
                                catch (Exception failure) { throw new RuntimeException(failure); }
                            });
                    Thread.sleep(650);
                    BoostNativeUiSupport.check(cancelledMove[0] > 4, "Cancelled input never moved native post panel");
                    BoostNativeUiSupport.check(!commentsActivity.isFinishing()
                                    && BoostNativeUiSupport.onMain(() -> decor.getAlpha() == 1f && loaded(decor) >= 2),
                            "Cancelled swipe hid/closed native post or lost its inline images");
                    scope.event("cancelled-physical-native-swipe-keeps-post-and-inline-media iteration=" + attempt);
                    if (scope.record) Thread.sleep(1300);
                    BoostNativeUiSupport.swipe(origin[0], origin[1], origin[2] * .95f, origin[1], 1300, null);
                    BoostNativeUiSupport.await(() -> commentsActivity.isFinishing()
                                    && BoostNativeUiSupport.onMain(() -> history.hasWindowFocus()),
                            "Committed physical swipe did not return to native History", 10000);
                    BoostNativeUiSupport.check(BoostNativeUiSupport.onMain(() -> decor.getAlpha() == 0f),
                            "Committed native callback did not hide closing inline post decor");
                    // Keep observing actual frames after History regains focus: the old
                    // comments decor must never become opaque again.
                    for (int frame = 0; frame < 12; frame++) {
                        Thread.sleep(50);
                        BoostNativeUiSupport.check(BoostNativeUiSupport.onMain(() ->
                                        decor.getAlpha() == 0f && history.hasWindowFocus()),
                                "Closing post reappeared after History regained focus");
                    }
                    scope.event("committed-physical-native-swipe-history-visible-no-post-redraw iteration=" + attempt);
                    if (scope.record) Thread.sleep(1800);
                }
                BoostNativeUiSupport.check(historyRequests.get() > 0 && threadRequests.get() > 0,
                        "Native History/comments did not use controlled real parser routes");
            } finally { PatchedditInstrumentation.instance.removeMonitor(safeRoutes); }
        }
    }

    static JSONObject post(String id) throws Exception {
        String html = "<p>Controlled native inline-media swipe fixture.</p>"
                + wideTable()
                + "<p><a href=\"" + PNG + "\">Red inline preview</a></p>"
                + "<p><a href=\"" + BLUE + "\">Blue inline preview</a></p>"
                + "<p><a href=\"" + GIF + "\">Animated inline preview</a></p>";
        return new JSONObject().put("id", id).put("name", "t3_" + id).put("title", TITLE)
                .put("author", "fixture_author").put("author_fullname", "t2_fixture")
                .put("subreddit", "patcheddit").put("subreddit_id", "t5_fixture")
                .put("subreddit_name_prefixed", "r/patcheddit").put("domain", "self.patcheddit")
                .put("permalink", "/r/patcheddit/comments/" + id + "/fixture/")
                .put("url", "https://www.reddit.com/r/patcheddit/comments/" + id + "/fixture/")
                .put("is_self", true).put("selftext", PNG + "\n\n" + BLUE + "\n\n" + GIF)
                .put("selftext_html", html).put("score", 12).put("ups", 12).put("downs", 0)
                .put("num_comments", 1).put("created_utc", 1577836800L).put("created", 1577836800L)
                .put("likes", JSONObject.NULL).put("thumbnail", "self").put("over_18", false)
                .put("saved", false).put("hidden", false).put("visited", false).put("clicked", false)
                .put("archived", false).put("locked", false).put("stickied", false)
                .put("spoiler", false).put("is_video", false).put("is_reddit_media_domain", false)
                .put("edited", false).put("distinguished", JSONObject.NULL).put("gilded", 0)
                .put("author_flair_text", JSONObject.NULL).put("author_flair_css_class", JSONObject.NULL)
                .put("link_flair_text", JSONObject.NULL).put("link_flair_css_class", JSONObject.NULL);
    }

    private static String wideTable() {
        StringBuilder html = new StringBuilder("<table><thead><tr>");
        for (int i = 0; i < 12; i++) html.append("<th>Wide_column_").append(i).append("</th>");
        html.append("</tr></thead><tbody><tr>");
        for (int i = 0; i < 12; i++) html.append("<td>Controlled_cell_").append(i).append("</td>");
        return html.append("</tr></tbody></table>").toString();
    }

    private static android.widget.HorizontalScrollView findTable(View root) {
        if (root instanceof android.widget.HorizontalScrollView) return (android.widget.HorizontalScrollView) root;
        if (root instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) root).getChildCount(); i++) {
            var value = findTable(((ViewGroup) root).getChildAt(i)); if (value != null) return value;
        }
        return null;
    }

    static JSONObject comment(String post) throws Exception {
        return new JSONObject().put("kind", "t1").put("data", new JSONObject()
                .put("id", "zpc1145").put("name", "t1_zpc1145").put("parent_id", "t3_" + post)
                .put("link_id", "t3_" + post).put("author", "fixture_commenter").put("subreddit", "patcheddit")
                .put("body", "Controlled comment below native inline post").put("body_html", "<p>Controlled comment below native inline post</p>")
                .put("score", 4).put("ups", 4).put("downs", 0).put("created_utc", 1577836810L)
                .put("created", 1577836810L).put("likes", JSONObject.NULL).put("saved", false)
                .put("gilded", 0).put("edited", false).put("controversiality", 0)
                .put("score_hidden", false).put("archived", false).put("locked", false).put("stickied", false)
                .put("author_cakeday", false).put("removed", false).put("approved", false)
                .put("can_mod_post", false).put("collapsed", false).put("author_is_blocked", false)
                .put("submitter", false).put("is_submitter", false).put("num_reports", 0)
                .put("banned_by", JSONObject.NULL).put("approved_by", JSONObject.NULL)
                .put("profile_img", "").put("distinguished", JSONObject.NULL).put("replies", ""));
    }

    static JSONObject listing(JSONArray rows) throws Exception {
        return new JSONObject().put("kind", "Listing").put("data", new JSONObject()
                .put("children", rows).put("after", JSONObject.NULL).put("before", JSONObject.NULL)
                .put("modhash", "").put("dist", rows.length()));
    }

    private static View findPanel(View root) {
        if (root.getClass().getName().equals("ew2")) return root;
        if (root instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) root).getChildCount(); i++) {
            View result = findPanel(((ViewGroup) root).getChildAt(i));
            if (result != null) return result;
        }
        return null;
    }

    private static float panelChildX(View panel) {
        return Math.abs(((ViewGroup) panel).getChildAt(0).getX());
    }

    private static int loaded(View root) {
        int count = 0;
        if (root instanceof ImageView
                && root.getClass().getName().endsWith("InlineMedia$MediaImage")) {
            var drawable = ((ImageView) root).getDrawable();
            if (drawable instanceof android.graphics.drawable.Animatable) count++;
            if (drawable instanceof android.graphics.drawable.BitmapDrawable) {
                Bitmap bitmap = ((android.graphics.drawable.BitmapDrawable) drawable).getBitmap();
                Bitmap readable = bitmap.getConfig() == Bitmap.Config.HARDWARE
                        ? bitmap.copy(Bitmap.Config.ARGB_8888, false) : bitmap;
                try {
                    int color = readable.getPixel(readable.getWidth() / 2, readable.getHeight() / 2);
                    if (color == Color.RED || color == Color.BLUE) count++;
                } finally { if (readable != bitmap) readable.recycle(); }
            }
        }
        if (root instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) root).getChildCount(); i++) {
            count += loaded(((ViewGroup) root).getChildAt(i));
        }
        return count;
    }
}

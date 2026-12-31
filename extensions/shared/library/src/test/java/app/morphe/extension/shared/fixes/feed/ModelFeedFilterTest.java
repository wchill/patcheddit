/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.extension.shared.fixes.feed;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import app.morphe.extension.shared.requests.ThingMetadata;
import app.morphe.extension.shared.requests.ThingMetadataCarrier;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

import static app.morphe.extension.shared.fixes.feed.FeedFilterRules.Field.*;
import static app.morphe.extension.shared.fixes.feed.FeedFilterRules.Metric.*;
import static app.morphe.extension.shared.fixes.feed.FeedFilterRules.PostType.*;
import static app.morphe.extension.shared.fixes.feed.FeedFilterRules.Toggle.*;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class ModelFeedFilterTest {
    @Test
    public void collapseKeepsTheBranchAndMarksOnlyMatchingComments() {
        ThingMetadataCarrier parent = () -> Map.of("feedFilter",
                Map.of("kind", "t1", "name", "t1_parent", "author", "Muted"));
        ThingMetadataCarrier reply = () -> Map.of("feedFilter",
                Map.of("kind", "t1", "parent_id", "t1_parent", "author", "Other"));
        var rows = new ArrayList<>(List.of(parent, reply));
        FeedFilterRules collapsed = new FeedFilterRules.Builder().rules(MUTED_AUTHORS, "Muted")
                .collapseComments(true).build();
        assertTrue(ModelFeedFilter.collapseComment(parent, collapsed));
        assertFalse(ModelFeedFilter.collapseComment(reply, collapsed));
        assertFalse(ModelFeedFilter.hideComment(parent, collapsed));
        assertFalse(ModelFeedFilter.pruneComments(rows, row -> row, collapsed));
        assertEquals(List.of(parent, reply), rows);

        FeedFilterRules hidden = new FeedFilterRules.Builder().rules(MUTED_AUTHORS, "Muted").build();
        assertTrue(ModelFeedFilter.hideComment(parent, hidden));
        assertFalse(ModelFeedFilter.collapseComment(parent, hidden));
        assertTrue(ModelFeedFilter.pruneComments(rows, row -> row, hidden));
        assertTrue(rows.isEmpty());
    }

    @Test
    public void mutesNamedAuthorsGloballyWithoutCheckingBlockStatus() throws JSONException {
        FeedFilterRules rules = new FeedFilterRules.Builder().rules(MUTED_AUTHORS, "u/Example_User\n/U/Another").build();
        String body = listing(
                with(post("mutedPost", "java", "", null, null), "author", "example_USER"),
                with(post("similarName", "android", "", null, null), "author", "Example_User_2"),
                with(with(comment("mutedComment"), "author", "another"), "replies",
                        listing(with(comment("replyBySomeoneElse"), "author", "SomeoneElse"))),
                with(with(comment("blockedOnly"), "author", "Blocked"), "author_is_blocked", true),
                with(comment("deleted"), "author", "[deleted]")).toString();

        assertEquals(List.of("similarName", "blockedOnly", "deleted"),
                ids(render(children(new JSONObject(annotate(body))), rules)));
        assertThrows(IllegalArgumentException.class, () -> MUTED_AUTHORS.validate("example*"));
    }

    @Test
    public void infersFlairWildcardsUnlessExactMatchingIsRequested() throws JSONException {
        FeedFilterRules rules = new FeedFilterRules.Builder()
                .rules(POST_FLAIR, "java: Help*\nandroid: exact:*Star*\nandroid: wildcard:Promo*\nandroid: exact:regex:News")
                .rules(POST_USER_FLAIR, "java: regex:^Contributor [0-9]+$")
                .rules(COMMENT_USER_FLAIR, "java: regex:(?i)^team ")
                .build();
        String body = listing(
                post("wildcard", "JAVA", "", "Help needed", null),
                post("literal", "Android", "", "*star*", null),
                post("notLiteral", "Android", "", "A star", null),
                post("explicitWildcard", "Android", "", "Promo code", null),
                post("explicitExact", "Android", "", "regex:news", null),
                post("notScoped", "Android", "", "Help needed", "Contributor 42"),
                post("postAuthor", "java", "", null, "Contributor 42"),
                post("postOnly", "java", "", null, "Team Red"),
                with(comment("commentAuthor"), "author_flair_text", "TEAM Red"),
                with(with(comment("otherSubComment"), "subreddit", "android"), "author_flair_text", "TEAM Red"))
                .toString();

        assertEquals(List.of("notLiteral", "notScoped", "postOnly", "otherSubComment"),
                ids(render(children(new JSONObject(annotate(body))), rules)));
        assertThrows(IllegalArgumentException.class, () -> POST_FLAIR.validate("java: regex:["));
        assertThrows(IllegalArgumentException.class, () -> POST_FLAIR.validate("java: wildcard:"));
    }

    @Test
    public void filtersSelectedPostTypesIncludingTheUnderlyingTypeOfCrossposts() throws JSONException {
        String body = listing(
                with(link("text", "java", "https://www.reddit.com/r/java/comments/abc/", null), "is_self", true),
                link("image", "java", "https://i.redd.it/example.JPG?width=600", null),
                with(with(link("gif", "java", "https://v.redd.it/gif", null), "is_video", true), "media",
                        new JSONObject().put("reddit_video", new JSONObject().put("is_gif", true))),
                with(thing("t3", "gallery"), "gallery_data", new JSONObject()),
                with(thing("t3", "video"), "post_hint", "hosted:video"),
                link("link", "java", "https://example.com/article", null),
                with(with(thing("t3", "poll"), "is_self", true), "poll_data", new JSONObject()),
                with(thing("t3", "crosspost"), "crosspost_parent_list",
                        new JSONArray().put(new JSONObject().put("post_hint", "image"))),
                with(thing("t3", "crosspostWithoutParent"), "crosspost_parent", "t3_original"),
                thing("t3", "unknown"),
                with(comment("comment"), "is_video", true)).toString();
        List<String> all = ids(children(new JSONObject(body)));
        Map<FeedFilterRules.PostType, List<String>> expected = Map.of(
                TEXT, List.of("text"), IMAGE, List.of("image", "crosspost"), GIF, List.of("gif"),
                GALLERY, List.of("gallery"), VIDEO, List.of("video"), LINK, List.of("link"),
                POLL, List.of("poll"), CROSSPOST, List.of("crosspost", "crosspostWithoutParent"));
        for (Map.Entry<FeedFilterRules.PostType, List<String>> entry : expected.entrySet()) {
            List<String> removed = new ArrayList<>(all);
            removed.removeAll(ids(render(children(new JSONObject(annotate(body))),
                    new FeedFilterRules.Builder().hide(entry.getKey()).build())));
            assertEquals(entry.getKey().name(), entry.getValue(), removed);
        }
    }

    @Test
    public void appliesIndependentInclusiveScoreAndCommentCountLimits() throws JSONException {
        FeedFilterRules rules = new FeedFilterRules.Builder()
                .range(POST_SCORE, "2", "10")
                .range(COMMENT_SCORE, "-3", "5")
                .range(POST_COMMENT_COUNT, "1", "20")
                .build();
        String body = listing(
                with(with(thing("t3", "exactMin"), "score", 2), "num_comments", 1),
                with(with(thing("t3", "exactMax"), "score", 10), "num_comments", 20),
                with(thing("t3", "lowPost"), "score", 1),
                with(thing("t3", "highPost"), "score", 11),
                with(thing("t3", "tooFewComments"), "num_comments", 0),
                with(thing("t3", "tooManyComments"), "num_comments", 21),
                with(with(thing("t3", "hiddenPostScore"), "score", 0), "hide_score", true),
                with(comment("lowComment"), "score", -4),
                with(comment("exactMinComment"), "score", -3),
                with(comment("exactMaxComment"), "score", 5),
                with(comment("highComment"), "score", 6),
                with(with(comment("hiddenCommentScore"), "score", -9), "score_hidden", true),
                comment("missingScore")).toString();

        assertEquals(List.of("exactMin", "exactMax", "hiddenPostScore", "exactMinComment", "exactMaxComment",
                        "hiddenCommentScore", "missingScore"),
                ids(render(children(new JSONObject(annotate(body))), rules)));
        assertThrows(IllegalArgumentException.class, () -> POST_COMMENT_COUNT.validate("-1", ""));
        assertThrows(IllegalArgumentException.class, () -> COMMENT_SCORE.validate("10", "2"));
        assertThrows(IllegalArgumentException.class, () -> POST_SCORE.validate("", "2.5"));
    }

    @Test
    public void matchesTitlesAndExactFlairsInTheirOwnScopesAndKeepsPagination() throws JSONException {
        FeedFilterRules rules = new FeedFilterRules.Builder()
                .rules(POST_TITLE, " unboxing \nregex:^Sale [0-9]+%")
                .rules(SUBREDDIT_POST_TITLE, "r/Java: release")
                .rules(POST_FLAIR, "java: Help")
                .rules(POST_USER_FLAIR, "/r/Java: Bot")
                .build();
        String body = listing(
                post("keyword", "Example", "UNBOXING 10", null, null),
                post("regex", "Java", "Sale 20%", null, null),
                post("scoped", "JAVA", "Patch Release", null, null),
                post("otherSub", "Android", "Patch Release", "Help", "Bot"),
                post("postFlair", "Java", "Question", "help", null),
                post("authorFlair", "Java", "Question", null, "BOT"),
                post("partialFlair", "java", "Question", "Help wanted", "Robotics bot"),
                with(thing("t5", "community"), "title", "Unboxing")).toString();

        JSONObject result = new JSONObject(annotate(body));
        assertEquals("t3_next", result.getJSONObject("data").getString("after"));
        assertEquals("t3_prev", result.getJSONObject("data").getString("before"));
        assertEquals(List.of("otherSub", "partialFlair", "community"), ids(render(children(result), rules)));
    }

    @Test
    public void matchesDomainsExactlyUnlessAHostWildcardIsSpecified() throws JSONException {
        FeedFilterRules rules = new FeedFilterRules.Builder()
                .rules(POST_DOMAIN, "Example.COM.\n*.example.net\nmedia*.example.org\n*.bücher.test")
                .rules(SUBREDDIT_POST_DOMAIN, "r/Java: scoped.test")
                .build();
        String body = listing(
                link("exact", "android", "https://example.com:8443/page", null),
                link("subdomain", "android", "https://www.example.com/page", "example.com"),
                link("unrelatedSuffix", "java", "https://otherexample.com/page", null),
                link("wildcard", "android", "https://a.b.example.net/page", null),
                link("wildcardApex", "android", "https://example.net/page", null),
                link("wildcardSuffix", "android", "https://a.example.net.evil.test/page", null),
                link("mixedWildcard", "android", "https://media12.example.org/page", null),
                link("international", "android", "https://shop.xn--bcher-kva.test/page", null),
                with(link("destination", "android", "https://reddit.com/short", "reddit.com"),
                        "url_overridden_by_dest", "https://example.com/target"),
                link("domainFallback", "android", null, "EXAMPLE.COM"),
                link("scoped", "JAVA", "https://scoped.test/page", null),
                link("wrongScope", "android", "https://scoped.test/page", null),
                with(link("selfPost", "java", "https://example.com/page", null), "is_self", true),
                with(comment("comment"), "url", "https://example.com/page")).toString();

        assertEquals(List.of("subdomain", "unrelatedSuffix", "wildcardApex", "wildcardSuffix",
                        "wrongScope", "selfPost", "comment"),
                ids(render(children(new JSONObject(annotate(body))), rules)));
        assertThrows(IllegalArgumentException.class, () -> POST_DOMAIN.validate("https://example.com/page"));
        assertThrows(IllegalArgumentException.class, () -> SUBREDDIT_POST_DOMAIN.validate("java: example.com:443"));
    }

    @Test
    public void matchesWholeCommunityNamesAndWildcardsButLeavesCommentsAndCommunityResults() throws JSONException {
        FeedFilterRules rules = new FeedFilterRules.Builder()
                .rules(POST_COMMUNITY, "/r/Java\nr/Test_*\n*_memes\nregex:(?i)ama")
                .build();
        String body = listing(
                post("exact", "JAVA", "", null, null),
                post("partial", "javascript", "", null, null),
                post("prefix", "java_news", "", null, null),
                with(thing("t3", "wildcard"), "subreddit_name_prefixed", "r/TEST_12"),
                post("emptyWildcard", "test_", "", null, null),
                post("suffixWildcard", "cat_memes", "", null, null),
                post("notWildcard", "pretest_12", "", null, null),
                post("regex", "AMA", "", null, null),
                post("prefixRegex", "IAmA", "", null, null),
                post("prefixAndSuffixRegex", "llamas", "", null, null),
                comment("comment"),
                with(thing("t5", "community"), "display_name", "Java")).toString();

        assertEquals(List.of("partial", "prefix", "notWildcard", "comment", "community"),
                ids(render(children(new JSONObject(annotate(body))), rules)));
        assertThrows(IllegalArgumentException.class, () -> POST_COMMUNITY.validate("java+android"));
    }

    @Test
    public void usesTheThingFlagForBothBlockedAuthorModes() {
        FeedFilterRules distinguished = new FeedFilterRules.Builder().enable(BLOCKED_DISTINGUISHED).build();
        FeedFilterRules all = new FeedFilterRules.Builder().enable(BLOCKED_ALL).build();

        assertTrue(distinguished.hides("t1", Map.of("author_is_blocked", true, "distinguished", "moderator")));
        assertFalse(distinguished.hides("t3", Map.of("author_is_blocked", true)));
        assertTrue(all.hides("t3", Map.of("author_is_blocked", true)));
        assertFalse(all.hides("t1", Map.of("author_is_blocked", false)));
        assertFalse(all.hides("t1", Map.of("author", "other")));
    }

    @Test
    public void refreshReplacesAnOldBlockedFlagWhenRedditClearsOrOmitsIt() throws JSONException {
        FeedFilterRules rules = new FeedFilterRules.Builder().enable(BLOCKED_ALL).build();
        JSONObject post = with(post("post", "java", "Title", null, null), "author_is_blocked", true);
        JSONObject cached = new JSONObject(annotate(listing(post).toString()));
        assertEquals(List.of(), ids(render(children(cached), rules)));

        JSONObject source = children(cached).getJSONObject(0).getJSONObject("data");
        source.put("author_is_blocked", false);
        JSONArray refreshed = children(new JSONObject(annotate(cached.toString())));
        assertEquals(List.of("post"), ids(render(refreshed, rules)));
        assertEquals(false, ((Map<?, ?>) new TestModel(refreshed.getJSONObject(0)).metadata
                .get(FeedFilterMetadata.KEY)).get("author_is_blocked"));

        source.remove("author_is_blocked");
        JSONArray omitted = children(new JSONObject(annotate(cached.toString())));
        assertEquals(List.of("post"), ids(render(omitted, rules)));
        assertFalse(((Map<?, ?>) new TestModel(omitted.getJSONObject(0)).metadata
                .get(FeedFilterMetadata.KEY)).containsKey("author_is_blocked"));
    }

    @Test
    public void leavesTheThreadHeaderAndRemovesMatchingRepliesWithTheirBranches() throws JSONException {
        FeedFilterRules rules = new FeedFilterRules.Builder().range(POST_SCORE, "1", "")
                .rules(COMMENT_BODY, " global word \nregex:^Offer [0-9]+$")
                .rules(SUBREDDIT_COMMENT_BODY, "java: regex:(?i)\\bscoped\\b")
                .rules(COMMENT_USER_FLAIR, "java: Reader")
                .build();
        JSONObject header = with(post("main", "java", "Title", null, null), "score", 0);
        JSONObject survivor = with(comment("survivor"), "replies",
                listing(with(comment("descendant"), "body", "GLOBAL WORD"), thing("more", "continuation")));
        JSONObject hidden = with(with(comment("hidden"), "body", "Scope: SCOPED"),
                "replies", listing(comment("innocentReply"), thing("more", "hiddenContinuation")));
        JSONObject regex = with(comment("regex"), "body", "Offer 52");
        JSONObject flair = with(comment("flair"), "author_flair_text", " reader ");
        JSONObject keep = with(with(comment("otherSub"), "subreddit", "android"), "body", "scoped");
        String thread = new JSONArray().put(listing(header))
                .put(listing(survivor, hidden, regex, flair, keep)).toString();

        JSONArray result = new JSONArray(annotate(thread));
        assertEquals(List.of("main"), ids(children(result.getJSONObject(0))));
        JSONArray comments = render(children(result.getJSONObject(1)), rules);
        assertEquals(List.of("survivor", "otherSub"), ids(comments));
        assertEquals(List.of("continuation"),
                ids(children(comments.getJSONObject(0).getJSONObject("data").getJSONObject("replies"))));
    }

    @Test
    public void prunesFlatCommentBranchesOutOfOrderAndTreatsScoreAndControversyIndependently() throws JSONException {
        JSONArray batch = new JSONArray()
                .put(parent(comment("hiddenGrandchild"), "hiddenChild"))
                .put(parent(comment("hiddenChild"), "zero"))
                .put(parent(thing("more", "hiddenContinuation"), "hiddenGrandchild"))
                .put(with(comment("zero"), "score", 0))
                .put(with(comment("negative"), "score", -1))
                .put(with(with(comment("positiveControversial"), "score", 12), "controversiality", 1))
                .put(with(with(comment("hiddenScore"), "score", 0), "score_hidden", true))
                .put(comment("missingScore"))
                .put(parent(thing("more", "keptContinuation"), "missingScore"));
        String body = new JSONObject().put("json", new JSONObject().put("errors", new JSONArray())
                .put("data", new JSONObject().put("things", batch))).toString();
        FeedFilterRules.Builder builder = new FeedFilterRules.Builder();
        FeedFilterRules nonPositive = builder.range(COMMENT_SCORE, "1", "").build();
        assertEquals(List.of("positiveControversial", "hiddenScore", "missingScore", "keptContinuation"),
                ids(render(more(annotate(body)), nonPositive)));
        assertEquals(List.of("hiddenScore", "missingScore", "keptContinuation"),
                ids(render(more(annotate(body)), builder.enable(CONTROVERSIAL_COMMENT).build())));
        String posts = listing(with(post("zero", "java", "", null, null), "score", 0),
                with(post("negative", "java", "", null, null), "score", -1),
                with(post("minimum", "java", "", null, null), "score", 1),
                with(with(post("hidden", "java", "", null, null), "score", 0), "hide_score", true)).toString();
        assertEquals(List.of("minimum", "hidden"), ids(render(children(new JSONObject(annotate(posts))),
                new FeedFilterRules.Builder().range(POST_SCORE, "1", "").build())));
    }

    @Test
    public void addsFilterInputsToPostsAndRepliesEvenWithNoRulesEnabled() throws JSONException {
        JSONObject original = with(post("original", "java", "Original", null, null), "is_gallery", true);
        JSONObject post = with(link("post", "java", "https://WWW.Example.com/article?tracking=value", "example.com"),
                "crosspost_parent_list", new JSONArray().put(original.getJSONObject("data")));
        JSONObject postData = post.getJSONObject("data").put("score", 0).put("num_comments", 42)
                .put("author", "example").put("distinguished", JSONObject.NULL).put("author_is_blocked", true)
                .put("link_flair_text", "News").put("author_flair_text", "Reader");
        postData.put("patchedditMetadata", new JSONObject().put("extraEmoji", "badge")
                .put("feedFilter", new JSONObject().put("author_is_blocked", true)));
        JSONObject reply = parent(with(comment("reply"), "body", "A nested reply"), "parent");
        JSONObject parent = with(comment("parent"), "replies", listing(reply));
        parent.getJSONObject("data").put("body", "Parent text").put("controversiality", 1)
                .put("score", -20).put("score_hidden", true).put("author_is_blocked", true);
        String thread = new JSONArray().put(listing(post)).put(listing(parent, thing("more", "continuation"))).toString();

        JSONArray result = new JSONArray(annotate(thread));
        JSONObject retained = children(result.getJSONObject(0)).getJSONObject(0).getJSONObject("data");
        JSONObject snapshot = retained.getJSONObject("patchedditMetadata").getJSONObject("feedFilter");
        assertTrue(retained.getBoolean("author_is_blocked"));
        assertEquals("badge", retained.getJSONObject("patchedditMetadata").getString("extraEmoji"));
        assertEquals("java", snapshot.getString("subreddit"));
        assertEquals("example", snapshot.getString("author"));
        assertEquals("post", snapshot.getString("id"));
        assertEquals("News", snapshot.getString("link_flair_text"));
        assertEquals("Reader", snapshot.getString("author_flair_text"));
        assertEquals(42, snapshot.getInt("num_comments"));
        assertEquals(0, snapshot.getInt("score"));
        assertTrue(snapshot.has("distinguished"));
        assertEquals("www.example.com", snapshot.getString("domain"));
        assertEquals("gallery", snapshot.getString("post_type"));
        assertTrue(snapshot.getBoolean("is_crosspost"));
        assertFalse(snapshot.has("url"));
        assertTrue(snapshot.getBoolean("author_is_blocked"));
        assertFalse(retained.getJSONArray("crosspost_parent_list").getJSONObject(0)
                .getJSONObject("patchedditMetadata").getJSONObject("feedFilter").getBoolean("is_crosspost"));

        JSONArray comments = children(result.getJSONObject(1));
        JSONObject keptParent = comments.getJSONObject(0).getJSONObject("data");
        JSONObject commentSnapshot = keptParent.getJSONObject("patchedditMetadata").getJSONObject("feedFilter");
        assertEquals("Parent text", commentSnapshot.getString("body"));
        assertEquals(1, commentSnapshot.getInt("controversiality"));
        assertTrue(commentSnapshot.getBoolean("score_hidden"));
        assertFalse(commentSnapshot.has("score"));
        assertTrue(commentSnapshot.getBoolean("author_is_blocked"));
        JSONObject replySnapshot = children(keptParent.getJSONObject("replies")).getJSONObject(0)
                .getJSONObject("data").getJSONObject("patchedditMetadata").getJSONObject("feedFilter");
        assertEquals("t1_parent", replySnapshot.getString("parent_id"));
        assertEquals("A nested reply", replySnapshot.getString("body"));
        assertEquals("more", comments.getJSONObject(1).getJSONObject("data").getJSONObject("patchedditMetadata")
                .getJSONObject("feedFilter").getString("kind"));
    }

    @Test
    public void apiAnnotationKeepsEveryFlatReplyForTheNativeFilter() throws JSONException {
        String body = new JSONObject().put("json", new JSONObject().put("data", new JSONObject().put("things",
                new JSONArray().put(parent(comment("child"), "blocked"))
                        .put(with(comment("blocked"), "author_is_blocked", true))
                        .put(with(comment("kept"), "name", "t1_kept"))))).toString();
        JSONArray things = more(annotate(body));
        assertEquals(List.of("child", "blocked", "kept"), ids(things));
        JSONObject thing = things.getJSONObject(2);
        assertEquals("t1_kept", thing.getJSONObject("data").getJSONObject("patchedditMetadata")
                .getJSONObject("feedFilter").getString("name"));
    }

    @Test
    public void leavesEligibleLegacyResponseUntouchedWhenFeedFilteringIsNotPatched() throws JSONException {
        String body = listing(post("direct", "java", "A post", null, null)).toString();
        assertSame(body, RedditFeedMetadata.annotateLegacyResponse(
                body, "https://oauth.reddit.com/r/java/hot", 200, "application/json", "GET"));
    }

    @Test
    public void deliversMetadataForAnExplicitPostLookupWithAllFiltersOff() throws Exception {
        String post = with(post("direct", "java", "A post", null, null), "hide_score", true).toString();
        OkHttpClient client = new OkHttpClient.Builder().addInterceptor(new FeedMetadataInterceptor())
                .addInterceptor(chain -> new Response.Builder().request(chain.request())
                        .protocol(Protocol.HTTP_1_1).code(200).message("OK")
                        .body(ResponseBody.create(post, MediaType.get("application/json")))
                        .build()).build();
        Request request = new Request.Builder().url("https://oauth.reddit.com/by_id/t3_direct").build();
        try (Response response = client.newCall(request).execute()) {
            JSONObject snapshot = new JSONObject(response.body().string()).getJSONObject("data")
                    .getJSONObject("patchedditMetadata").getJSONObject("feedFilter");
            assertEquals("A post", snapshot.getString("title"));
            assertTrue(snapshot.getBoolean("hide_score"));
            assertFalse(snapshot.has("score"));
        }
    }

    @Test
    public void leavesOtherResponsesUntouchedAndRejectsInvalidRules() throws JSONException {
        String body = listing(with(comment("blocked"), "author_is_blocked", true)).toString();
        String error = "{\"json\":{\"errors\":[[\"EXAMPLE\"]],\"data\":{\"things\":[]}}}";
        assertSame(error, annotate(error));
        String malformed = body + " {";
        assertSame(malformed, annotate(malformed));
        assertFalse(RedditFeedMetadata.matchesRequest("POST", "oauth.reddit.com", "/api/comment"));
        assertFalse(RedditFeedMetadata.matchesRequest("GET", "reddit.com.example.org", "/hot"));
        assertEquals("Line 2: use subreddit: rule.", assertThrows(IllegalArgumentException.class,
                () -> SUBREDDIT_POST_TITLE.validate("r/java: test\ninvalid")).getMessage());
        assertThrows(IllegalArgumentException.class, () -> COMMENT_BODY.validate("regex:["));
    }

    @Test
    public void rewritesOnlyEligibleFinalHttpResponsesAndPreservesUnchangedBodiesAndHeaders() throws Exception {
        String body = listing(with(comment("blocked"), "author_is_blocked", true)).toString();
        String base = "https://oauth.reddit.com";
        OkHttpClient client = new OkHttpClient.Builder().addInterceptor(new FeedMetadataInterceptor())
                .addInterceptor(chain -> new Response.Builder().request(chain.request().newBuilder()
                                .url(chain.request().url().toString().replace("https://fixture.example", base)).build())
                        .protocol(Protocol.HTTP_1_1).code(200).message("OK")
                        .header("ETag", "fixture").header("Content-Length", Integer.toString(body.length()))
                        .body(ResponseBody.create(body, MediaType.get("application/json")))
                        .build()).build();
        try (Response response = client.newCall(new Request.Builder().url("https://fixture.example/hot").build()).execute()) {
            assertEquals(List.of("blocked"), ids(children(new JSONObject(response.body().string()))));
            assertNull(response.header("ETag"));
            assertNull(response.header("Content-Length"));
        }
        for (String path : List.of("/api/info", "/by_id/t3_example")) {
            try (Response response = client.newCall(new Request.Builder().url(base + path).build()).execute()) {
                JSONArray children = children(new JSONObject(response.body().string()));
                assertEquals(List.of("blocked"), ids(children));
                assertTrue(children.getJSONObject(0).getJSONObject("data").has("patchedditMetadata"));
            }
        }
        try (Response response = client.newCall(new Request.Builder().url("https://notreddit.com/hot").build()).execute()) {
            assertEquals(body, response.body().string());
            assertEquals("fixture", response.header("ETag"));
        }
    }

    private static String annotate(String body) {
        return RedditFeedMetadata.annotateResponse(body);
    }

    private static final class TestModel implements ThingMetadataCarrier {
        final JSONObject thing;
        final Map<String, Object> metadata;

        TestModel(JSONObject thing) throws JSONException {
            this.thing = thing;
            metadata = ThingMetadata.decode(thing.getJSONObject("data").optJSONObject(ThingMetadata.KEY));
        }

        @Override public Map<String, Object> getPatchedditMetadata() {
            return metadata;
        }
    }

    private static JSONArray render(JSONArray things, FeedFilterRules rules) throws JSONException {
        List<TestModel> models = new ArrayList<>();
        for (int i = 0; i < things.length(); i++) models.add(new TestModel(things.getJSONObject(i)));
        ModelFeedFilter.prunePosts(models, rules);
        ModelFeedFilter.pruneComments(models, model -> model, rules);
        JSONArray visible = new JSONArray();
        for (TestModel model : models) {
            JSONObject replyListing = model.thing.getJSONObject("data").optJSONObject("replies");
            if (replyListing != null) {
                replyListing.getJSONObject("data").put("children", render(children(replyListing), rules));
            }
            visible.put(model.thing);
        }
        return visible;
    }

    private static JSONObject post(String id, String subreddit, String title, String flair, String authorFlair)
            throws JSONException {
        return with(with(with(with(thing("t3", id), "subreddit", subreddit), "title", title),
                "link_flair_text", flair), "author_flair_text", authorFlair);
    }

    private static JSONObject comment(String id) throws JSONException {
        return with(thing("t1", id), "subreddit", "java");
    }

    private static JSONObject link(String id, String subreddit, String url, String domain) throws JSONException {
        return with(with(post(id, subreddit, "", null, null), "url", url), "domain", domain);
    }

    private static JSONObject thing(String kind, String id) throws JSONException {
        return new JSONObject().put("kind", kind).put("data", new JSONObject().put("id", id));
    }

    private static JSONObject with(JSONObject thing, String key, Object value) throws JSONException {
        thing.getJSONObject("data").put(key, value);
        return thing;
    }

    private static JSONObject parent(JSONObject thing, String parent) throws JSONException {
        return with(thing, "parent_id", "t1_" + parent);
    }

    private static JSONObject listing(JSONObject... things) throws JSONException {
        return new JSONObject().put("kind", "Listing")
                .put("data", new JSONObject().put("after", "t3_next").put("before", "t3_prev")
                        .put("children", new JSONArray(things)));
    }

    private static JSONArray children(JSONObject listing) throws JSONException {
        return listing.getJSONObject("data").getJSONArray("children");
    }

    private static JSONArray more(String body) throws JSONException {
        return new JSONObject(body).getJSONObject("json").getJSONObject("data").getJSONArray("things");
    }

    private static List<String> ids(JSONArray array) throws JSONException {
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) ids.add(array.getJSONObject(i).getJSONObject("data").getString("id"));
        return ids;
    }
}

/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.extension.shared.settings;

import org.junit.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import app.morphe.extension.shared.fixes.feed.FeedFilterRules;
import app.morphe.extension.shared.fixes.feed.ModelFeedFilter;
import app.morphe.extension.shared.requests.ThingMetadataCarrier;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class FeedFilterSettingsTest {
    @Test
    public void defaultsToCollapseWithoutEnablingAnyFilters() {
        var rules = FeedFilterSettings.compile(Map.of());
        assertTrue(rules.collapsesComments());
        assertTrue(rules.isEmpty());
        assertFalse(FeedFilterSettings.compile(Map.of(FeedFilterRules.COMMENT_MODE_KEY, "hide")).collapsesComments());
    }

    @Test
    public void readsSavedPostTypeAndAOneSidedScoreLimit() {
        FeedFilterRules filters = FeedFilterSettings.compile(Map.of(
                FeedFilterRules.POST_TYPES_KEY, Set.of("image"),
                FeedFilterRules.Metric.POST_SCORE.key(false), "3"));
        ThingMetadataCarrier keep = post(Map.of("kind", "t3", "score", 3));
        List<ThingMetadataCarrier> models = new ArrayList<>(List.of(
                post(Map.of("kind", "t3", "post_type", "image", "score", 2)),
                post(Map.of("kind", "t3", "score", 4)), keep));
        ModelFeedFilter.prunePosts(models, filters);
        assertEquals(List.of(keep), models);
    }

    @Test
    public void switchesPauseOnlyTheirOwnKarmaFiltersWithoutClearingLimits() {
        var postScore = FeedFilterRules.Metric.POST_SCORE;
        var commentScore = FeedFilterRules.Metric.COMMENT_SCORE;
        var commentCount = FeedFilterRules.Metric.POST_COMMENT_COUNT;
        var saved = new HashMap<String, Object>(Map.of(
                postScore.key(true), "1", postScore.toggleKey(), false,
                commentScore.key(true), "1", commentScore.toggleKey(), true,
                commentCount.key(true), "2"));
        ThingMetadataCarrier lowScore = post(Map.of("kind", "t3", "score", 0, "num_comments", 2));
        ThingMetadataCarrier lowCount = post(Map.of("kind", "t3", "score", 1, "num_comments", 1));
        var posts = new ArrayList<>(List.of(lowScore, lowCount));
        ModelFeedFilter.prunePosts(posts, FeedFilterSettings.compile(saved));
        assertEquals(List.of(lowScore), posts);

        saved.put(postScore.toggleKey(), true);
        saved.put(commentScore.toggleKey(), false);
        assertTrue(ModelFeedFilter.prunePosts(posts, FeedFilterSettings.compile(saved)));

        assertTrue(FeedFilterSettings.compile(Map.of(
                commentScore.key(true), "1", commentScore.toggleKey(), false)).isEmpty());
        assertFalse(FeedFilterSettings.compile(Map.of(
                commentScore.key(true), "1", commentScore.toggleKey(), true)).isEmpty());
    }

    @Test
    public void commentCountSwitchPausesSavedLimitsAndLeavesKarmaFilteringActive() {
        var count = FeedFilterRules.Metric.POST_COMMENT_COUNT;
        var score = FeedFilterRules.Metric.POST_SCORE;
        var saved = new HashMap<String, Object>(Map.of(
                count.key(true), "3", count.toggleKey(), false,
                score.key(false), "10", score.toggleKey(), true));
        ThingMetadataCarrier fewComments = post(Map.of("kind", "t3", "num_comments", 2, "score", 10));
        ThingMetadataCarrier highScore = post(Map.of("kind", "t3", "num_comments", 3, "score", 11));
        ThingMetadataCarrier keep = post(Map.of("kind", "t3", "num_comments", 3, "score", 10));
        var posts = new ArrayList<>(List.of(fewComments, highScore, keep));
        ModelFeedFilter.prunePosts(posts, FeedFilterSettings.compile(saved));
        assertEquals(List.of(fewComments, keep), posts);

        saved.put(count.toggleKey(), true);
        ModelFeedFilter.prunePosts(posts, FeedFilterSettings.compile(saved));
        assertEquals(List.of(keep), posts);
    }

    @Test
    public void groupsLegacyRulesBySubredditAndDeletesOnlyTheChosenGroup() {
        var field = FeedFilterRules.Field.SUBREDDIT_POST_TITLE;
        var list = new FeedFilterRuleList(field,
                "/r/Java: regex:^Offer:.*\njava: homework\n/r/android: release\nunscoped legacy rule", Set.of("kotlin"));

        assertEquals(Set.of("android", "java", "kotlin"), list.subreddits());
        assertEquals("regex:^Offer:.*", FeedFilterRuleList.displayText(list.rulesFor("java").get(0), "java"));
        assertEquals(List.of("unscoped legacy rule"), list.rulesFor(null));
        assertThrows(IllegalArgumentException.class, list::activeRuleCounts);
        list.removeRule("unscoped legacy rule");
        assertEquals(Map.of("android", 1, "java", 2), list.activeRuleCounts());
        list.removeSubreddit("java");
        assertEquals(Set.of("android", "kotlin"), list.subreddits());
        assertEquals(Map.of("android", 1), list.activeRuleCounts());
    }

    @Test
    public void validatesNewRulesAndRetainsAnEmptySubredditUntilItIsDeleted() {
        var field = FeedFilterRules.Field.SUBREDDIT_COMMENT_BODY;
        var list = new FeedFilterRuleList(field, "r/android: release", Set.of());
        assertThrows(IllegalArgumentException.class, () -> list.addSubreddit("/r/Android"));
        assertThrows(IllegalArgumentException.class, () -> list.addSubreddit("r/java/r/android"));
        String subreddit = list.addSubreddit("/r/Java");
        assertThrows(IllegalArgumentException.class, () -> list.addRule(subreddit, "regex:["));
        assertEquals("r/android: release", list.serialize());

        String rule = list.addRule(subreddit, "regex:^question:.*");
        assertEquals("java: regex:^question:.*", rule);
        assertThrows(IllegalArgumentException.class, () -> list.addRule(subreddit, "regex:^question:.*"));
        list.removeRule(rule);
        var reloaded = new FeedFilterRuleList(field, list.serialize(), list.explicitSubreddits());
        assertEquals(Set.of("android", "java"), reloaded.subreddits());
        assertTrue(reloaded.rulesFor("java").isEmpty());
        reloaded.removeSubreddit("java");
        assertEquals(Set.of("android"), reloaded.subreddits());
    }

    @Test
    public void ignoresRemovedQuickToggles() {
        assertTrue(FeedFilterSettings.compile(Map.of(
                "morphe_feed_filter_zero_post", true, "morphe_feed_filter_non_positive_comment", true)).isEmpty());
    }

    private static ThingMetadataCarrier post(Map<String, Object> input) {
        return () -> Map.of("feedFilter", input);
    }
}

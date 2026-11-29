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
import static org.junit.Assert.assertTrue;

public class FeedFilterSettingsTest {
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
    public void ignoresRemovedQuickToggles() {
        assertTrue(FeedFilterSettings.compile(Map.of(
                "morphe_feed_filter_zero_post", true, "morphe_feed_filter_non_positive_comment", true)).isEmpty());
    }

    private static ThingMetadataCarrier post(Map<String, Object> input) {
        return () -> Map.of("feedFilter", input);
    }
}

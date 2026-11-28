/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.extension.shared.settings;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import app.morphe.extension.shared.fixes.feed.FeedFilterRules;
import app.morphe.extension.shared.fixes.feed.ModelFeedFilter;
import app.morphe.extension.shared.requests.ThingMetadataCarrier;

import static org.junit.Assert.assertEquals;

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

    private static ThingMetadataCarrier post(Map<String, Object> input) {
        return () -> Map.of("feedFilter", input);
    }
}

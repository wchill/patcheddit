/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.extension.shared.settings;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import app.morphe.extension.shared.fixes.feed.FeedFilterRules;

final class FeedFilterRuleList {
    private final FeedFilterRules.Field field;
    private final List<String> rules = new ArrayList<>();
    private final Set<String> explicitSubreddits = new TreeSet<>();

    FeedFilterRuleList(FeedFilterRules.Field field, String savedRules, Set<String> subreddits) {
        this.field = field;
        for (String line : savedRules.split("\n")) {
            String rule = line.trim();
            if (!rule.isEmpty()) rules.add(rule);
        }
        explicitSubreddits.addAll(subreddits);
    }

    Set<String> subreddits() {
        Set<String> result = new TreeSet<>(explicitSubreddits);
        for (String rule : rules) {
            String subreddit = scope(rule);
            if (subreddit != null) result.add(subreddit);
        }
        return result;
    }

    List<String> rulesFor(String subreddit) {
        List<String> result = new ArrayList<>();
        for (String rule : rules) {
            if (subreddit == null ? scope(rule) == null : subreddit.equals(scope(rule))) result.add(rule);
        }
        return result;
    }

    Map<String, Integer> activeRuleCounts() {
        field.validate(serialize());
        Map<String, Integer> counts = new HashMap<>();
        for (String rule : rules) {
            String subreddit = scope(rule);
            if (subreddit != null) counts.put(subreddit, counts.getOrDefault(subreddit, 0) + 1);
        }
        return counts;
    }

    String addSubreddit(String draft) {
        String name = FeedFilterRules.ruleSubreddit(draft);
        if (name == null) throw new IllegalArgumentException("Enter a single subreddit name.");
        if (subreddits().contains(name)) throw new IllegalArgumentException("This subreddit is already on the list.");
        explicitSubreddits.add(name);
        return name;
    }

    String addRule(String subreddit, String draft) {
        String text = draft.trim();
        if (text.isEmpty() || text.indexOf('\n') >= 0 || text.indexOf('\r') >= 0) {
            throw new IllegalArgumentException("Enter one rule.");
        }
        boolean exists = false;
        for (String rule : rulesFor(subreddit)) {
            if (text.equals(displayText(rule, subreddit))) {
                exists = true;
                break;
            }
        }
        String rule = subreddit == null ? text : subreddit + ": " + text;
        if (!exists) {
            String existing = serialize();
            field.validate(existing.isEmpty() ? rule : existing + "\n" + rule);
            rules.add(rule);
        }
        return rule;
    }

    void removeRule(String rule) {
        if (!rules.remove(rule)) return;
        String subreddit = scope(rule);
        // Keep the subreddit available for new rules even when its last rule is removed.
        if (subreddit != null) explicitSubreddits.add(subreddit);
    }

    void removeSubreddit(String subreddit) {
        explicitSubreddits.remove(subreddit);
        for (Iterator<String> iterator = rules.iterator(); iterator.hasNext(); ) {
            if (subreddit.equals(scope(iterator.next()))) iterator.remove();
        }
    }

    String serialize() {
        StringBuilder text = new StringBuilder();
        for (String rule : rules) {
            if (text.length() != 0) text.append('\n');
            text.append(rule);
        }
        return text.toString();
    }

    Set<String> explicitSubreddits() {
        return new TreeSet<>(explicitSubreddits);
    }

    static String displayText(String rule, String subreddit) {
        return subreddit == null ? rule : rule.substring(rule.indexOf(':') + 1).trim();
    }

    private String scope(String rule) {
        if (!field.isSubredditScoped()) return null;
        int separator = rule.indexOf(':');
        return separator < 0 ? null : FeedFilterRules.ruleSubreddit(rule.substring(0, separator));
    }
}

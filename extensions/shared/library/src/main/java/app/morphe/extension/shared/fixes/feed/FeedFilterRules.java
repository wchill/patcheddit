/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.extension.shared.fixes.feed;

import com.google.re2j.Pattern;
import com.google.re2j.PatternSyntaxException;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.IDN;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import okhttp3.HttpUrl;

public final class FeedFilterRules {
    public static final String PREFIX = "morphe_feed_filter_";
    public static final String POST_TYPES_KEY = PREFIX + "post_types";
    public static final String COMMENT_MODE_KEY = PREFIX + "comment_mode";
    public static final String COLLAPSE_COMMENTS = "collapse";
    public static final String HIDE_COMMENTS = "hide";
    private static final java.util.regex.Pattern SUBREDDIT =
            java.util.regex.Pattern.compile("[a-zA-Z0-9_]{1,21}");
    private static final java.util.regex.Pattern USERNAME =
            java.util.regex.Pattern.compile("[a-zA-Z0-9_-]{1,20}");
    private static final int MAX_RULES_PER_FIELD = 100;
    private static final int MAX_RULE_LENGTH = 8192;

    public enum Toggle {
        BLOCKED_DISTINGUISHED, BLOCKED_ALL, CONTROVERSIAL_COMMENT;

        public String key() {
            return PREFIX + name().toLowerCase(Locale.ROOT);
        }
    }

    public enum PostType {
        TEXT("Text"), IMAGE("Images"), GIF("GIFs"), GALLERY("Galleries"),
        VIDEO("Videos"), LINK("Links"), POLL("Polls"), CROSSPOST("Crossposts (any type)");

        public final String label;

        PostType(String label) {
            this.label = label;
        }

        public String value() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public enum Metric {
        POST_SCORE(true), COMMENT_SCORE(true), POST_COMMENT_COUNT(false);

        public final boolean signed;

        Metric(boolean signed) {
            this.signed = signed;
        }

        public String key(boolean minimum) {
            return PREFIX + (minimum ? "min_" : "max_") + name().toLowerCase(Locale.ROOT);
        }

        public String toggleKey() {
            return PREFIX + "enable_" + name().toLowerCase(Locale.ROOT);
        }

        public void validate(String minimum, String maximum) {
            range(minimum, maximum);
        }

        private Range range(String minimum, String maximum) {
            Integer min = limit(minimum);
            Integer max = limit(maximum);
            if (min != null && max != null && min > max) {
                throw new IllegalArgumentException("The minimum cannot be greater than the maximum.");
            }
            return new Range(min, max);
        }

        private Integer limit(String text) {
            String value = text.trim();
            if (value.isEmpty()) return null;
            int result;
            try {
                result = Integer.parseInt(value);
            } catch (NumberFormatException failure) {
                throw new IllegalArgumentException("Enter a whole number or leave it blank.");
            }
            if (!signed && result < 0) throw new IllegalArgumentException("Comment counts cannot be negative.");
            return result;
        }
    }

    private static final class Range {
        final Integer minimum, maximum;

        Range(Integer minimum, Integer maximum) {
            this.minimum = minimum;
            this.maximum = maximum;
        }

        boolean hides(double value) {
            return (minimum != null && value < minimum) || (maximum != null && value > maximum);
        }
    }

    public enum Field {
        POST_TITLE(false), SUBREDDIT_POST_TITLE(true), COMMENT_BODY(false), SUBREDDIT_COMMENT_BODY(true),
        POST_FLAIR(true), POST_USER_FLAIR(true), COMMENT_USER_FLAIR(true),
        POST_DOMAIN(false), SUBREDDIT_POST_DOMAIN(true), POST_COMMUNITY(false), MUTED_AUTHORS(false);

        private final boolean scoped;

        Field(boolean scoped) {
            this.scoped = scoped;
        }

        public boolean isSubredditScoped() {
            return scoped;
        }

        public String key() {
            return PREFIX + name().toLowerCase(Locale.ROOT);
        }

        public void validate(String text) {
            parse(text);
        }

        private Map<String, List<TextMatch>> parse(String text) {
            if (text.length() > (MAX_RULE_LENGTH + 2) * MAX_RULES_PER_FIELD) {
                throw new IllegalArgumentException("These rules are too long.");
            }
            Map<String, List<TextMatch>> matches = new HashMap<>();
            int count = 0, lineNumber = 0;
            for (String line : text.split("\n", -1)) {
                lineNumber++;
                line = line.trim();
                if (line.isEmpty()) continue;
                if (++count > MAX_RULES_PER_FIELD) {
                    throw new IllegalArgumentException("Enter at most " + MAX_RULES_PER_FIELD + " rules.");
                }
                if (line.length() > MAX_RULE_LENGTH) {
                    throw invalid(lineNumber, "the rule is too long.");
                }
                String subreddit = "";
                if (scoped) {
                    int separator = line.indexOf(':');
                    if (separator < 0) throw invalid(lineNumber, "use subreddit: rule.");
                    subreddit = ruleSubreddit(line.substring(0, separator));
                    if (subreddit == null) {
                        throw invalid(lineNumber, "enter a single subreddit name.");
                    }
                    line = line.substring(separator + 1).trim();
                }
                TextMatch rule = parseLine(line, lineNumber);
                matches.computeIfAbsent(subreddit, unused -> new ArrayList<>()).add(rule);
            }
            return matches;
        }

        private TextMatch parseLine(String line, int lineNumber) {
            if (line.isEmpty()) throw invalid(lineNumber, "enter a nonempty rule.");
            switch (this) {
                case POST_FLAIR:
                case POST_USER_FLAIR:
                case COMMENT_USER_FLAIR:
                    if (line.startsWith("regex:")) return regex(line, lineNumber);
                    boolean exact = line.startsWith("exact:");
                    if (exact || line.startsWith("wildcard:")) {
                        line = line.substring(line.indexOf(':') + 1).trim();
                    }
                    if (line.isEmpty()) throw invalid(lineNumber, "enter a nonempty rule.");
                    String flair = line.toLowerCase(Locale.ROOT);
                    TextMatch flairMatch = exact ? flair::equals : wildcard(flair);
                    return value -> flairMatch.matches(value.trim().toLowerCase(Locale.ROOT));
                case MUTED_AUTHORS:
                    String author = normalizeName(line, "/u/", "u/");
                    if (!USERNAME.matcher(author).matches()) {
                        throw invalid(lineNumber, "enter one Reddit username.");
                    }
                    return author::equalsIgnoreCase;
                case POST_DOMAIN:
                case SUBREDDIT_POST_DOMAIN:
                    String host = normalizeDomain(line, true);
                    if (host == null) {
                        throw invalid(lineNumber, "enter a domain without a URL scheme, port or path; * is allowed.");
                    }
                    return wildcard(host);
                case POST_COMMUNITY:
                    if (line.startsWith("regex:")) return regex(line, lineNumber);
                    String community = normalizeSubreddit(line);
                    String literals = community.replace("*", "");
                    if (community.isEmpty() || (!literals.isEmpty() && !SUBREDDIT.matcher(literals).matches())) {
                        throw invalid(lineNumber, "enter a community name using only letters, numbers, underscores, or * wildcards.");
                    }
                    return wildcard(community);
                default:
                    if (line.startsWith("regex:")) return regex(line, lineNumber);
                    String keyword = line.startsWith("keyword:") ? line.substring("keyword:".length()) : line;
                    if (keyword.trim().isEmpty()) throw invalid(lineNumber, "enter a nonempty rule.");
                    String literal = keyword.toLowerCase(Locale.ROOT);
                    return value -> value.toLowerCase(Locale.ROOT).contains(literal);
            }
        }

        private static TextMatch regex(String line, int lineNumber) {
            String expression = line.substring("regex:".length());
            if (expression.trim().isEmpty()) throw invalid(lineNumber, "enter a nonempty rule.");
            try {
                Pattern pattern = Pattern.compile(expression);
                return value -> pattern.matcher(value).find();
            } catch (PatternSyntaxException exception) {
                throw invalid(lineNumber, exception.getDescription() + ".");
            }
        }

        private static IllegalArgumentException invalid(int line, String reason) {
            return new IllegalArgumentException("Line " + line + ": " + reason);
        }
    }

    @FunctionalInterface
    private interface TextMatch {
        boolean matches(String value);
    }

    private static TextMatch wildcard(String pattern) {
        if (pattern.indexOf('*') < 0) return pattern::equals;
        StringBuilder expression = new StringBuilder();
        String[] parts = pattern.split("\\*+", -1);
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) expression.append(".*");
            expression.append(Pattern.quote(parts[i]));
        }
        Pattern glob = Pattern.compile(expression.toString());
        return value -> glob.matcher(value).matches();
    }

    public static final class Builder {
        private int enabled;
        private boolean collapseComments;
        private final EnumMap<Field, Map<String, List<TextMatch>>> rules = new EnumMap<>(Field.class);
        private final EnumSet<PostType> postTypes = EnumSet.noneOf(PostType.class);
        private final EnumMap<Metric, Range> ranges = new EnumMap<>(Metric.class);

        public Builder enable(Toggle toggle) {
            enabled |= bit(toggle);
            return this;
        }

        public Builder collapseComments(boolean collapse) {
            collapseComments = collapse;
            return this;
        }

        public Builder rules(Field field, String text) {
            Map<String, List<TextMatch>> parsed = field.parse(text);
            if (parsed.isEmpty()) rules.remove(field);
            else rules.put(field, parsed);
            return this;
        }

        public Builder hide(PostType postType) {
            postTypes.add(postType);
            return this;
        }

        public Builder range(Metric metric, String minimum, String maximum) {
            Range range = metric.range(minimum, maximum);
            if (range.minimum == null && range.maximum == null) ranges.remove(metric);
            else ranges.put(metric, range);
            return this;
        }

        public FeedFilterRules build() {
            return new FeedFilterRules(enabled, collapseComments, new EnumMap<>(rules), postTypes.clone(),
                    new EnumMap<>(ranges));
        }
    }

    private final int enabled;
    private final boolean collapseComments;
    private final EnumMap<Field, Map<String, List<TextMatch>>> rules;
    private final EnumSet<PostType> postTypes;
    private final EnumMap<Metric, Range> ranges;

    private FeedFilterRules(int enabled, boolean collapseComments, EnumMap<Field, Map<String, List<TextMatch>>> rules,
                            EnumSet<PostType> postTypes, EnumMap<Metric, Range> ranges) {
        this.enabled = enabled;
        this.collapseComments = collapseComments;
        this.rules = rules;
        this.postTypes = postTypes;
        this.ranges = ranges;
    }

    public boolean isEmpty() {
        return enabled == 0 && rules.isEmpty() && postTypes.isEmpty() && ranges.isEmpty();
    }

    public boolean collapsesComments() {
        return collapseComments;
    }

    boolean hides(String kind, Map<?, ?> data) {
        if (data == null || (!"t3".equals(kind) && !"t1".equals(kind))) return false;
        String author = text(data, "author");
        if (matches(Field.MUTED_AUTHORS, "", author)) return true;
        if (Boolean.TRUE.equals(data.get("author_is_blocked"))) {
            String distinguished = text(data, "distinguished");
            if (has(Toggle.BLOCKED_ALL) || (has(Toggle.BLOCKED_DISTINGUISHED)
                    && distinguished != null && !distinguished.isEmpty() && !"no".equalsIgnoreCase(distinguished))) {
                return true;
            }
        }
        boolean post = "t3".equals(kind);
        Object score = data.get("score");
        if (score instanceof Number && !Boolean.TRUE.equals(data.get("score_hidden"))
                && !Boolean.TRUE.equals(data.get("hide_score"))) {
            if (outside(post ? Metric.POST_SCORE : Metric.COMMENT_SCORE, ((Number) score).doubleValue())) return true;
        }
        if (post) {
            Object count = data.get("num_comments");
            if (count instanceof Number) {
                double value = ((Number) count).doubleValue();
                if (value >= 0 && outside(Metric.POST_COMMENT_COUNT, value)) return true;
            }
            if (postTypes.contains(PostType.CROSSPOST) && Boolean.TRUE.equals(data.get("is_crosspost"))) return true;
            String type = text(data, "post_type");
            for (PostType hidden : postTypes) if (hidden.value().equals(type)) return true;
        }
        Object controversiality = data.get("controversiality");
        if (!post && has(Toggle.CONTROVERSIAL_COMMENT) && controversiality instanceof Number
                && ((Number) controversiality).intValue() == 1) return true;

        String name = subredditName(text(data, "subreddit"), text(data, "subreddit_name_prefixed"));
        if (post) {
            String title = text(data, "title");
            if (matches(Field.POST_TITLE, "", title) || matches(Field.SUBREDDIT_POST_TITLE, name, title)
                    || matches(Field.POST_FLAIR, name, text(data, "link_flair_text"))
                    || matches(Field.POST_USER_FLAIR, name, text(data, "author_flair_text"))
                    || matches(Field.POST_COMMUNITY, "", name)) {
                return true;
            }
            List<TextMatch> global = candidates(Field.POST_DOMAIN, "");
            List<TextMatch> scoped = candidates(Field.SUBREDDIT_POST_DOMAIN, name);
            if (global == null && scoped == null) return false;
            String domain = text(data, "domain");
            return matches(global, domain) || matches(scoped, domain);
        }
        String body = text(data, "body");
        return matches(Field.COMMENT_BODY, "", body) || matches(Field.SUBREDDIT_COMMENT_BODY, name, body)
                || matches(Field.COMMENT_USER_FLAIR, name, text(data, "author_flair_text"));
    }

    private List<TextMatch> candidates(Field field, String subreddit) {
        Map<String, List<TextMatch>> bySubreddit = rules.get(field);
        return bySubreddit == null ? null : bySubreddit.get(subreddit);
    }

    private boolean matches(Field field, String subreddit, String value) {
        return matches(candidates(field, subreddit), value);
    }

    private static boolean matches(List<TextMatch> candidates, String value) {
        if (candidates == null || value == null || value.isEmpty()) return false;
        for (TextMatch candidate : candidates) {
            if (candidate.matches(value)) return true;
        }
        return false;
    }

    private static int bit(Toggle toggle) {
        return 1 << toggle.ordinal();
    }

    private boolean has(Toggle toggle) {
        return (enabled & bit(toggle)) != 0;
    }

    private boolean outside(Metric metric, double value) {
        Range range = ranges.get(metric);
        return range != null && range.hides(value);
    }

    static boolean hasVisibleScore(JSONObject data) {
        return data.opt("score") instanceof Number && !data.optBoolean("score_hidden") && !data.optBoolean("hide_score");
    }

    static String subredditName(JSONObject data) {
        return subredditName(text(data, "subreddit"), text(data, "subreddit_name_prefixed"));
    }

    private static String subredditName(String name, String prefixed) {
        String value = name == null ? prefixed : name;
        return value == null ? "" : normalizeSubreddit(value);
    }

    private static String normalizeSubreddit(String name) {
        return normalizeName(name, "/r/", "r/");
    }

    public static String ruleSubreddit(String name) {
        String normalized = normalizeSubreddit(name.trim());
        return SUBREDDIT.matcher(normalized).matches() ? normalized : null;
    }

    private static String normalizeName(String name, String prefix, String shortPrefix) {
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.startsWith(prefix)) return lower.substring(prefix.length());
        return lower.startsWith(shortPrefix) ? lower.substring(shortPrefix.length()) : lower;
    }

    static HttpUrl postUrl(JSONObject data) {
        HttpUrl url = parseUrl(text(data, "url_overridden_by_dest"));
        return url != null ? url : parseUrl(text(data, "url"));
    }

    private static HttpUrl parseUrl(String value) {
        return value == null ? null : HttpUrl.parse(value);
    }

    static String postDomain(JSONObject data, String subreddit) {
        if (data.optBoolean("is_self")) return null;
        // Reddit's domain summary can omit a subdomain (for example, www).
        HttpUrl url = postUrl(data);
        String target = url == null ? null : normalizeDomain(url.host(), false);
        if (target != null) return target;
        String domain = normalizeDomain(text(data, "domain"), false);
        return ("self." + subreddit).equals(domain) ? null : domain;
    }

    private static String normalizeDomain(String value, boolean allowWildcard) {
        if (value == null || value.isEmpty()) return null;
        String domain = value.trim().toLowerCase(Locale.ROOT);
        if (domain.endsWith(".")) domain = domain.substring(0, domain.length() - 1);
        StringBuilder normalized = new StringBuilder();
        try {
            for (String label : domain.split("\\.", -1)) {
                if (label.isEmpty()) return null;
                String ascii;
                if (allowWildcard && label.indexOf('*') >= 0) {
                    String sample = label.replace('*', 'a');
                    if (!sample.equals(IDN.toASCII(sample, IDN.USE_STD3_ASCII_RULES))) return null;
                    ascii = label;
                } else {
                    ascii = IDN.toASCII(label, IDN.USE_STD3_ASCII_RULES);
                    if (ascii.indexOf('.') >= 0) return null;
                }
                if (normalized.length() > 0) normalized.append('.');
                normalized.append(ascii.toLowerCase(Locale.ROOT));
            }
        } catch (IllegalArgumentException invalidDomain) {
            return null;
        }
        return normalized.length() <= 253 ? normalized.toString() : null;
    }

    static String text(JSONObject object, String key) {
        Object value = object.opt(key);
        return value instanceof String ? (String) value : null;
    }

    static String text(Map<?, ?> object, String key) {
        Object value = object.get(key);
        return value instanceof String ? (String) value : null;
    }
}

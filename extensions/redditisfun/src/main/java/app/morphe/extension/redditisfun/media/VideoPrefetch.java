/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.extension.redditisfun.media;

import android.os.SystemClock;
import android.util.LruCache;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import okhttp3.Headers;
import okhttp3.HttpUrl;
import okhttp3.Interceptor;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Fetches a Reddit video's manifest and the start of its likeliest tracks when its post appears in a feed,
 * then answers the player's identical requests from memory. Each video costs three small requests,
 * about 5 KB in total.
 */
@SuppressWarnings("unused")
public final class VideoPrefetch implements Interceptor {
    private static final int MAX_WAITING = 4, MAX_SEEN = 512, MAX_BODY = 64 * 1024;
    private static final long FRESH_MILLIS = TimeUnit.MINUTES.toMillis(10);
    private static final Pattern REPRESENTATION = Pattern.compile(
            "<Representation\\b([^>]*)>(.*?)</Representation>", Pattern.DOTALL);
    private static final Pattern BANDWIDTH = Pattern.compile("\\bbandwidth=\"(\\d{1,10})\"");
    private static final Pattern MIME = Pattern.compile("\\bmimeType=\"(video|audio)/mp4\"");
    private static final Pattern BASE = Pattern.compile("<BaseURL>\\s*([A-Za-z0-9_.-]{1,64})\\s*</BaseURL>");
    private static final Pattern INDEX = Pattern.compile("\\bindexRange=\"(\\d{1,9})-(\\d{1,9})\"");
    private static final Pattern INITIALIZATION = Pattern.compile("<Initialization\\b[^>]*\\brange=\"(\\d{1,9})-(\\d{1,9})\"");

    private static final LruCache<String, Entry> READY = new LruCache<String, Entry>(2 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Entry value) { return value.body.length + 1024; }
    };
    private static final LinkedHashSet<String> SEEN = new LinkedHashSet<>();
    private static final ArrayDeque<String> WAITING = new ArrayDeque<>();
    private static final ThreadPoolExecutor WORKERS = new ThreadPoolExecutor(2, 2, 30, TimeUnit.SECONDS,
            new LinkedBlockingQueue<>(), task -> new Thread(task, "PatchedditPrefetch"));
    private static OkHttpClient client;

    static { WORKERS.allowCoreThreadTimeOut(true); }

    private static final class Entry {
        final int code;
        final Headers headers;
        final byte[] body;
        final long created = SystemClock.elapsedRealtime();

        Entry(int code, Headers headers, byte[] body) {
            this.code = code; this.headers = headers; this.body = body;
        }
    }

    private static final class Track {
        String url, range;
        boolean video;
        long bandwidth;
    }

    /** Called when a post row is shown; {@code manifest} is the post's DASH manifest URL or null. */
    public static void onPostBound(String manifest) {
        try {
            if (manifest == null || manifest.length() > 512) return;
            HttpUrl url = HttpUrl.parse(manifest);
            if (url == null || !url.isHttps() || !url.host().equals("v.redd.it") || url.pathSize() != 2
                    || !url.pathSegments().get(1).equals("DASHPlaylist.mpd")) return;
            String key = url.toString();
            synchronized (SEEN) {
                if (!SEEN.add(key)) return;
                if (SEEN.size() > MAX_SEEN) SEEN.remove(SEEN.iterator().next());
                WAITING.addLast(key);
                // Scrolling quickly past posts drops them instead of queueing requests.
                while (WAITING.size() > MAX_WAITING) SEEN.remove(WAITING.removeFirst());
            }
            WORKERS.execute(VideoPrefetch::next);
        } catch (RuntimeException ignored) {
            // Prefetching is best effort; the player fetches whatever is missing.
        }
    }

    private static void next() {
        String manifest;
        synchronized (SEEN) { manifest = WAITING.pollLast(); }
        if (manifest == null) return;
        try {
            HttpUrl url = HttpUrl.get(manifest);
            Entry entry = fetch(url, null);
            if (entry == null) return;
            for (Track track : likelyTracks(url, new String(entry.body, StandardCharsets.UTF_8))) {
                fetch(HttpUrl.get(track.url), track.range);
            }
        } catch (IOException | RuntimeException ignored) {
            // Best effort.
        }
    }

    /** The best audio track and the best video track, with the byte range a player reads first. */
    private static List<Track> likelyTracks(HttpUrl manifest, String xml) {
        List<Track> video = new ArrayList<>();
        Track audio = null;
        Matcher representation = REPRESENTATION.matcher(xml);
        String mime = null;
        int position = 0;
        while (representation.find()) {
            // The media type is usually declared once on the enclosing adaptation set.
            Matcher declared = MIME.matcher(xml.substring(position, representation.start()) + representation.group(1));
            while (declared.find()) mime = declared.group(1);
            position = representation.end();
            Matcher bandwidth = BANDWIDTH.matcher(representation.group(1));
            Matcher base = BASE.matcher(representation.group(2));
            Matcher index = INDEX.matcher(representation.group(2));
            Matcher initialization = INITIALIZATION.matcher(representation.group(2));
            if (!bandwidth.find() || !base.find() || !index.find() || !initialization.find()) continue;
            long first = Long.parseLong(initialization.group(1)), end = Long.parseLong(index.group(2));
            // Only the common layout: initialization immediately followed by the index, read in one request.
            if (Long.parseLong(initialization.group(2)) + 1 != Long.parseLong(index.group(1)) || end >= MAX_BODY) continue;
            HttpUrl url = manifest.resolve(base.group(1));
            if (url == null || !url.host().equals("v.redd.it")) continue;
            Track track = new Track();
            track.url = url.toString();
            track.range = "bytes=" + first + "-" + end;
            track.bandwidth = Long.parseLong(bandwidth.group(1));
            track.video = "video".equals(mime) || (mime == null && !base.group(1).contains("AUDIO"));
            if (track.video) video.add(track);
            else if (audio == null || track.bandwidth > audio.bandwidth) audio = track;
        }
        video.sort((left, right) -> Long.compare(right.bandwidth, left.bandwidth));
        List<Track> result = new ArrayList<>(video.subList(0, Math.min(1, video.size())));
        if (audio != null) result.add(audio);
        return result;
    }

    private static Entry fetch(HttpUrl url, String range) throws IOException {
        String key = key(url, range);
        Entry cached = READY.get(key);
        if (cached != null) return cached;
        Request.Builder request = new Request.Builder().url(url);
        if (range != null) request.header("Range", range);
        try (Response response = client().newCall(request.build()).execute()) {
            ResponseBody body = response.body();
            if ((response.code() != 200 && response.code() != 206) || body == null
                    || body.contentLength() > MAX_BODY) return null;
            byte[] bytes = body.bytes();
            if (bytes.length > MAX_BODY) return null;
            Entry entry = new Entry(response.code(), response.headers(), bytes);
            READY.put(key, entry);
            return entry;
        }
    }

    private static synchronized OkHttpClient client() {
        if (client == null) {
            client = new OkHttpClient.Builder().connectTimeout(5, TimeUnit.SECONDS)
                    .readTimeout(5, TimeUnit.SECONDS).callTimeout(8, TimeUnit.SECONDS).build();
        }
        return client;
    }

    private static String key(HttpUrl url, String range) {
        return url + "|" + (range == null ? "" : range);
    }

    @Override
    public Response intercept(Chain chain) throws IOException {
        Request request = chain.request();
        if (!request.method().equals("GET") || !request.url().host().equals("v.redd.it")) return chain.proceed(request);
        Entry entry = READY.get(key(request.url(), request.header("Range")));
        if (entry == null || SystemClock.elapsedRealtime() - entry.created > FRESH_MILLIS) return chain.proceed(request);
        String type = entry.headers.get("Content-Type");
        return new Response.Builder().request(request).protocol(Protocol.HTTP_2).code(entry.code)
                .message(entry.code == 206 ? "Partial Content" : "OK")
                .headers(entry.headers.newBuilder().removeAll("Content-Encoding")
                        .set("Content-Length", Integer.toString(entry.body.length)).build())
                .body(ResponseBody.create(entry.body, type == null ? null : MediaType.parse(type))).build();
    }
}

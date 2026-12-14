/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */
package app.patcheddit.fixture;

import android.content.Context;
import android.os.AsyncTask;
import android.os.Bundle;

import org.json.JSONArray;
import org.json.JSONObject;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

/** Separate, owned JRAW client; never writes the native singleton's auth/session fields. */
public final class BoostSafeApiDeviceTest {
    public static void run(Context context, Bundle args) throws Exception {
        ClassLoader loader = context.getClassLoader();
        onMain(() -> loader.loadClass("nd2").getMethod("D").invoke(null));
        if ("public-read".equals(args.getString("phase")) || "public-read-extended".equals(args.getString("phase"))) {
            publicRead(loader, "public-read-extended".equals(args.getString("phase")));
            return;
        }
        android.app.Activity showcase = null;
        if ("true".equals(args.getString("record"))) {
            showcase = PatchedditInstrumentation.instance.startActivitySync(new android.content.Intent()
                    .setClassName(context, "com.rubenmayayo.reddit.ui.preferences.v2.SettingsActivityCompat")
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
            android.app.Activity host = showcase;
            onMain(() -> {
                android.widget.TextView text = new android.widget.TextView(host);
                text.setTextColor(android.graphics.Color.BLACK);
                text.setBackgroundColor(android.graphics.Color.WHITE);
                text.setTextSize(20); text.setPadding(24, 70, 24, 24);
                text.setText("Public fixture: 30-api-bundle\nOwned native JRAW client; preserved real account untouched\nRunning actual native History dispatch, JSON fallback, redirect credential boundaries…");
                host.setContentView(text);
                return null;
            });
            Thread.sleep(8000);
        }
        Class<?> reddit = loader.loadClass("net.dean.jraw.RedditClient");
        Class<?> agent = loader.loadClass("net.dean.jraw.http.UserAgent");
        var agentConstructor = agent.getDeclaredConstructor(String.class);
        agentConstructor.setAccessible(true);
        Object client = reddit.getConstructor(agent).newInstance(
                agentConstructor.newInstance("android:patcheddit-safe-fixture:1"));
        Class<?> authMethod = loader.loadClass("net.dean.jraw.http.AuthenticationMethod");
        Class<?> mapper = loader.loadClass("com.fasterxml.jackson.databind.ObjectMapper");
        Object json = mapper.getMethod("readTree", String.class).invoke(mapper.getConstructor().newInstance(),
                "{\"access_token\":\"synthetic-owned-client-only\",\"token_type\":\"bearer\",\"expires_in\":3600}");
        Object guest = authMethod.getField("USERLESS_APP").get(null);
        Object auth = loader.loadClass("net.dean.jraw.http.oauth.OAuthData")
                .getConstructor(authMethod, loader.loadClass("com.fasterxml.jackson.databind.JsonNode"))
                .newInstance(guest, json);
        field(reddit, "authData").set(client, auth);
        field(reddit, "authMethod").set(client, guest);
        Object adapter = reddit.getMethod("getHttpAdapter").invoke(client);
        Class<?> nativeSession = loader.loadClass("nd2");
        Object singleton = field(nativeSession, "r").get(null);
        Object nativeClient = field(nativeSession, "e").get(singleton);
        check(adapter != reddit.getMethod("getHttpAdapter").invoke(nativeClient),
                "Refusing to replace a shared native-session adapter");
        Field http = field(adapter.getClass(), "http");
        Object original = http.get(adapter);
        Object builder = call(original, "newBuilder");
        Class<?> interceptor = loader.loadClass("okhttp3.Interceptor");
        boolean installed = false;
        for (Object hook : (List<?>) call(original, "interceptors")) {
            if (hook.getClass().getName().equals("app.morphe.extension.shared.fixes.api.RedditInfoResponsePatch")) installed = true;
        }
        if (!installed) {
            Object shim = loader.loadClass("app.morphe.extension.shared.fixes.api.RedditInfoResponsePatch")
                    .getConstructor(boolean.class).newInstance(true);
            builder.getClass().getMethod("addInterceptor", interceptor).invoke(builder, shim);
        }
        Class<?> chain = loader.loadClass("okhttp3.Interceptor$Chain");
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        List<String> batches = java.util.Collections.synchronizedList(new ArrayList<>());
        List<String> routes = java.util.Collections.synchronizedList(new ArrayList<>());
        java.util.concurrent.atomic.AtomicReference<String> failureMode = new java.util.concurrent.atomic.AtomicReference<>("");
        Object transport = Proxy.newProxyInstance(loader, new Class<?>[]{interceptor}, (proxy, method, values) -> {
            if (method.getDeclaringClass() == Object.class) {
                if (method.getName().equals("toString")) return "owned synthetic API transport";
                if (method.getName().equals("hashCode")) return System.identityHashCode(proxy);
                return proxy == values[0];
            }
            Object request = chain.getMethod("request").invoke(values[0]);
            Object url = call(request, "url");
            String path = java.net.URI.create(url.toString()).getPath();
            routes.add(path);
            if (path.startsWith("/by_id/")) {
                check(path.split(",").length == 10, "History did not keep bounded ten-ID pages");
                if (!failureMode.get().isEmpty() && !failureMode.get().equals("missing")
                        && !failureMode.get().equals("focused")) {
                    int code = failureMode.get().equals("json403") ? 403 : Integer.parseInt(failureMode.get());
                    return response(loader, request, code, "application/json",
                            "{\"error\":" + code + ",\"message\":\"Owned synthetic API failure\"}");
                }
                return response(loader, request, 403, "text/html", "blocked");
            }
            if (path.equals("/api/info.json")) {
                String ids = (String) url.getClass().getMethod("queryParameter", String.class).invoke(url, "id");
                batches.add(ids);
                if (failureMode.get().equals("focused"))
                    return response(loader, request, 403, "text/html", "blocked");
                if (failureMode.get().equals("missing"))
                    return response(loader, request, 200, "application/json", listing(null));
                if (batches.size() == 1) {
                    entered.countDown();
                    check(release.await(10, TimeUnit.SECONDS), "Other requests waited for History");
                }
                return response(loader, request, 200, "application/json", listing(ids.split(",")[0].substring(3)));
            }
            if (failureMode.get().equals("focused") && path.startsWith("/comments/edgefocused")) {
                if (!path.equals("/comments/edgefocused0.json") && !path.equals("/comments/edgefocused1.json"))
                    return response(loader, request, 404, "application/json", "{\"error\":404}");
                JSONObject posts = new JSONObject(listing("unrelated"));
                if (path.equals("/comments/edgefocused1.json")) {
                    posts.getJSONObject("data").getJSONArray("children").put(new JSONObject(listing("edgefocused1"))
                            .getJSONObject("data").getJSONArray("children").getJSONObject(0));
                }
                return response(loader, request, 200, "application/json",
                        new JSONArray().put(posts).put(new JSONObject(listing(null))).toString());
            }
            check(path.equals("/r/Android/hot") || path.equals("/r/all/top/.json"),
                    "Unexpected owned-client route");
            return response(loader, request, 200, "application/json", listing(null));
        });
        builder.getClass().getMethod("addInterceptor", interceptor).invoke(builder, transport);
        http.set(adapter, call(builder, "build"));
        Class<?> paginator = loader.loadClass("net.dean.jraw.paginators.Paginator");
        String[] ids = IntStream.range(0, 200).mapToObj(index -> "t3_fixture" + index).toArray(String[]::new);
        Object history = loader.loadClass("net.dean.jraw.paginators.SpecificPaginator")
                .getConstructor(reddit, String[].class).newInstance(client, ids);
        Class<?> presenterType = loader.loadClass("c23");
        Object presenter = loader.loadClass("c43").getConstructor().newInstance();
        Method load = presenterType.getMethod("g", paginator, boolean.class);
        try {
            AsyncTask<?, ?, ?> first = (AsyncTask<?, ?, ?>) onMain(() -> {
                load.invoke(presenter, history, false);
                Object worker = field(presenterType, "e").get(presenter);
                for (Field member : worker.getClass().getDeclaredFields()) {
                    if (AsyncTask.class.isAssignableFrom(member.getType())) {
                        member.setAccessible(true);
                        return member.get(worker);
                    }
                }
                throw new AssertionError("Native presenter did not retain its asynchronous worker");
            });
            check(entered.await(10, TimeUnit.SECONDS),
                    "Owned History did not reach its fallback; captured request count=" + routes.size()
                            + ", worker status=" + first.getStatus());
            AsyncTask<Void, Void, Object> other = new AsyncTask<>() {
                @Override protected Object doInBackground(Void... unused) {
                    try {
                        Object feed = loader.loadClass("net.dean.jraw.paginators.SubredditPaginator")
                                .getConstructor(reddit, String.class, String[].class)
                                .newInstance(client, "Android", new String[0]);
                        return paginator.getMethod("next").invoke(feed);
                    } catch (Exception failure) {
                        throw new AssertionError(failure);
                    }
                }
            };
            onMain(other::execute);
            check(other.get(3, TimeUnit.SECONDS) != null, "History blocked the default serial AsyncTask queue");
            release.countDown();
            first.get(10, TimeUnit.SECONDS);
            check((Boolean) paginator.getMethod("hasNext").invoke(history), "Owned History lost continuation");
            paginator.getMethod("next").invoke(history);
            check(batches.size() == 2 && batches.get(0).equals(String.join(",", List.of(ids).subList(0, 10)))
                    && batches.get(1).equals(String.join(",", List.of(ids).subList(10, 20))),
                    "History skipped/repeated IDs or exceeded fallback bounds");
            for (String mode : new String[]{"json403", "429", "500", "missing"}) {
                failureMode.set(mode);
                String[] edgeIds = IntStream.range(0, 20).mapToObj(index -> "t3_edge" + mode + index).toArray(String[]::new);
                Object edge = loader.loadClass("net.dean.jraw.paginators.SpecificPaginator")
                        .getConstructor(reddit, String[].class).newInstance(client, edgeIds);
                int requestsBefore = routes.size(), infoBefore = batches.size();
                boolean rejected = false;
                try {
                    Object resultPage = paginator.getMethod("next").invoke(edge);
                    List<?> children = resultPage instanceof List<?> ? (List<?>) resultPage
                            : (List<?>) resultPage.getClass().getMethod("getChildren").invoke(resultPage);
                    check(mode.equals("missing") && children.isEmpty(),
                            "Owned HTTP error invented accepted API content");
                } catch (java.lang.reflect.InvocationTargetException expected) {
                    rejected = true;
                }
                Bundle metrics = new Bundle();
                metrics.putString("stream", "OWNED_API_ERROR_METRICS mode=" + mode
                        + " requests=" + (routes.size() - requestsBefore) + " rejected=" + rejected + "\n");
                PatchedditInstrumentation.instance.sendStatus(0, metrics);
                check(routes.size() - requestsBefore <= edgeIds.length,
                        "Owned API error exceeded the finite input-sized request budget");
                if (mode.equals("json403")) check(rejected && batches.size() == infoBefore,
                        "Legitimate JSON403 was mistaken for HTML-block fallback");
                if (mode.equals("missing")) check(!rejected && batches.size() == infoBefore + (edgeIds.length + 9) / 10
                                && !(Boolean) paginator.getMethod("hasNext").invoke(edge),
                        "Missing children did not exhaust its finite ordered ten-ID lookup batches");
                Bundle outcome = new Bundle();
                outcome.putString("stream", "PASS owned native API boundary mode=" + mode
                        + " requests=" + (routes.size() - requestsBefore) + " rejected=" + rejected + "\n");
                PatchedditInstrumentation.instance.sendStatus(0, outcome);
            }
            failureMode.set("focused");
            String[] focusedIds = IntStream.range(0, 20).mapToObj(index -> "t3_edgefocused" + index).toArray(String[]::new);
            Object focused = loader.loadClass("net.dean.jraw.paginators.SpecificPaginator")
                    .getConstructor(reddit, String[].class).newInstance(client, focusedIds);
            Object focusedPage = paginator.getMethod("next").invoke(focused);
            List<?> recovered = focusedPage instanceof List<?> ? (List<?>) focusedPage
                    : (List<?>) focusedPage.getClass().getMethod("getChildren").invoke(focusedPage);
            check(recovered.size() == 1, "History accepted an unrelated post or discarded its valid page");
            check("t3_edgefocused1".equals(recovered.get(0).getClass().getMethod("getFullName").invoke(recovered.get(0))),
                    "History returned a different post than the requested entry");
            Object exhaustedPage = paginator.getMethod("next").invoke(focused);
            List<?> exhausted = exhaustedPage instanceof List<?> ? (List<?>) exhaustedPage
                    : (List<?>) exhaustedPage.getClass().getMethod("getChildren").invoke(exhaustedPage);
            check(exhausted.isEmpty() && !(Boolean) paginator.getMethod("hasNext").invoke(focused),
                    "History's unavailable trailing page did not terminate");
            failureMode.set("");
            verifyShareResolver(loader);
            if (showcase != null) {
                android.app.Activity host = showcase;
                onMain(() -> {
                    android.widget.TextView text = new android.widget.TextView(host);
                    text.setTextColor(android.graphics.Color.BLACK); text.setBackgroundColor(android.graphics.Color.WHITE);
                    text.setTextSize(20); text.setPadding(24, 70, 24, 24);
                    text.setText("Public fixture: 30-api-bundle\nPASS actual native outer History scheduling\nPASS HTML 403 -> /api/info.json fallback\nPASS ordered 10-ID pages and continuation\nPASS unrelated serial request while History waits\nPASS isolated share redirects / comment context\nPASS invalid destinations rejected; fake bearer only to OAuth host\nNo real tokens/session changed; network outcomes synthetic");
                    host.setContentView(text);
                    return null;
                });
                Thread.sleep(7000);
            }
            Bundle result = new Bundle();
            result.putString("stream", "PASS owned JRAW client: HTML-403 fallback, ten-ID ordered History pages, "
                    + "continuation, concurrent native outer scheduling; no native auth/session replaced\n");
            PatchedditInstrumentation.instance.sendStatus(0, result);
        } finally {
            release.countDown();
            http.set(adapter, original);
            if (showcase != null) {
                android.app.Activity host = showcase;
                onMain(() -> { host.finish(); return null; });
            }
        }
    }

    private static void verifyShareResolver(ClassLoader loader) throws Exception {
        Class<?> factory = loader.loadClass("app.morphe.extension.shared.fixes.slink.SafeRedirects$ConnectionFactory");
        Class<?> resolver = loader.loadClass("app.morphe.extension.shared.fixes.slink.ShareLinkResolver");
        Method resolve = resolver.getDeclaredMethod("resolve", String.class, String.class, factory);
        resolve.setAccessible(true);
        int[] mode = {0}, calls = {0};
        Object owned = Proxy.newProxyInstance(loader, new Class<?>[]{factory}, (proxy, method, values) -> {
            java.net.URI uri = (java.net.URI) values[0];
            check(uri.getHost().equals("oauth.reddit.com") || uri.getHost().equals("www.reddit.com"),
                    "Unsafe share destination was requested");
            calls[0]++;
            return new java.net.HttpURLConnection(uri.toURL()) {
                @Override public int getResponseCode() throws java.io.IOException {
                    String auth = getRequestProperty("Authorization");
                    check(uri.getHost().equals("oauth.reddit.com") ? "Bearer fixture-owned".equals(auth) : auth == null,
                            "Synthetic bearer crossed the OAuth host boundary");
                    check(!getInstanceFollowRedirects(), "Automatic redirects were not disabled");
                    if (mode[0] == 1 && uri.getHost().equals("oauth.reddit.com")) throw new java.io.IOException("Owned outage");
                    return 302;
                }
                @Override public String getHeaderField(String key) {
                    if (!"Location".equalsIgnoreCase(key)) return null;
                    return mode[0] == 2 ? "https://unsafe.example/target" :
                            "/r/patcheddit/comments/abc123/fixture/def456?context=3&share_id=discard";
                }
                @Override public void disconnect() {}
                @Override public boolean usingProxy() { return false; }
                @Override public void connect() {}
            };
        });
        String source = "https://www.reddit.com/r/patcheddit/s/fixture";
        String expected = "https://www.reddit.com/r/patcheddit/comments/abc123/fixture/def456?context=3";
        check(expected.equals(resolve.invoke(null, source, "fixture-owned", owned)), "Share comment/context normalization failed");
        mode[0] = 1;
        check(expected.equals(resolve.invoke(null, source, "fixture-owned", owned)), "Public fallback after owned OAuth outage failed");
        mode[0] = 2;
        check(resolve.invoke(null, source, "fixture-owned", owned) == null, "Unsafe share destination was accepted");
        int before = calls[0];
        check(resolve.invoke(null, "https://evil.example/r/patcheddit/s/fixture", "fixture-owned", owned) == null
                && calls[0] == before, "Unsupported input performed a request");
    }

    private static String listing(String slug) throws Exception {
        JSONArray posts = new JSONArray();
        if (slug != null) posts.put(new JSONObject().put("kind", "t3").put("data", new JSONObject()
                .put("name", "t3_" + slug).put("id", slug).put("subreddit", "Android")
                .put("title", "Synthetic safe API fixture").put("author", "fixture")));
        return new JSONObject().put("kind", "Listing").put("data", new JSONObject()
                .put("children", posts).put("before", JSONObject.NULL).put("after", JSONObject.NULL)).toString();
    }

    private static void publicRead(ClassLoader loader, boolean extended) throws Exception {
        Object adapter = null, original = null;
        Field http = null;
        try {
            Class<?> sessionType = loader.loadClass("nd2");
            Object session = field(sessionType, "r").get(null);
            sessionType.getMethod("b").invoke(session);
            Object client = field(sessionType, "e").get(session);
            Class<?> reddit = loader.loadClass("net.dean.jraw.RedditClient");
            adapter = reddit.getMethod("getHttpAdapter").invoke(client);
            http = field(adapter.getClass(), "http");
            original = http.get(adapter);
            Object builder = call(original, "newBuilder");
            Class<?> interceptor = loader.loadClass("okhttp3.Interceptor");
            Class<?> chain = loader.loadClass("okhttp3.Interceptor$Chain");
            Class<?> requestType = loader.loadClass("okhttp3.Request");
            List<String> allRoutes = new ArrayList<>();
            Object observer = Proxy.newProxyInstance(loader, new Class<?>[]{interceptor}, (proxy, method, values) -> {
                if (method.getDeclaringClass() == Object.class) {
                    if (method.getName().equals("toString")) return "read-only public route observer";
                    if (method.getName().equals("hashCode")) return System.identityHashCode(proxy);
                    return proxy == values[0];
                }
                Object request = chain.getMethod("request").invoke(values[0]);
                check("GET".equals(requestType.getMethod("method").invoke(request)),
                        "Public listing attempted a non-GET operation");
                Object url = requestType.getMethod("url").invoke(request);
                String path = (String) call(url, "encodedPath");
                if (path.startsWith("/r/all/")) allRoutes.add(path);
                return chain.getMethod("proceed", requestType).invoke(values[0], request);
            });
            builder.getClass().getMethod("addNetworkInterceptor", interceptor).invoke(builder, observer);
            http.set(adapter, call(builder, "build"));
            Object feed = loader.loadClass("net.dean.jraw.paginators.SubredditPaginator")
                    .getConstructor(reddit, String.class, String[].class)
                    .newInstance(client, "all", new String[0]);
            Class<?> paginator = loader.loadClass("net.dean.jraw.paginators.Paginator");
            paginator.getMethod("setLimit", int.class).invoke(feed, 1);
            Object listing = paginator.getMethod("next").invoke(feed);
            check(listing != null && allRoutes.stream().anyMatch(path -> path.endsWith(".json")),
                    "Native r/all request did not reach Reddit's JSON route");
            if (extended) {
                List<?> posts = listing instanceof List<?> ? (List<?>) listing : (List<?>) call(listing, "getChildren");
                check(!posts.isEmpty(), "Live public listing has no controlled-read candidate");
                String id = (String) call(posts.get(0), "getId");
                Object thread = reddit.getMethod("getSubmission", String.class).invoke(client, id);
                check(thread != null, "Native authenticated public thread read returned no model");
                Object pictures = loader.loadClass("net.dean.jraw.paginators.SubredditPaginator")
                        .getConstructor(reddit, String.class, String[].class)
                        .newInstance(client, "pics", new String[0]);
                paginator.getMethod("setLimit", int.class).invoke(pictures, 50);
                Object page = paginator.getMethod("next").invoke(pictures);
                List<?> candidates = page instanceof List<?> ? (List<?>) page : (List<?>) call(page, "getChildren");
                Object gallery = null;
                for (Object candidate : candidates) {
                    Object raw = call(candidate, "getDataNode");
                    Object flag = raw.getClass().getMethod("get", String.class).invoke(raw, "is_gallery");
                    if (flag != null && (Boolean) call(flag, "asBoolean")) { gallery = candidate; break; }
                }
                check(gallery != null, "Live safe public gallery candidate absent from the bounded pics sample");
                Object galleryThread = reddit.getMethod("getSubmission", String.class)
                        .invoke(client, (String) call(gallery, "getId"));
                Object rawGallery = call(galleryThread, "getDataNode");
                Object metadata = rawGallery.getClass().getMethod("get", String.class).invoke(rawGallery, "media_metadata");
                check(metadata != null && (Boolean) metadata.getClass().getMethod("isObject").invoke(metadata)
                                && (Integer) metadata.getClass().getMethod("size").invoke(metadata) > 0,
                        "Native authenticated public gallery read lost gallery metadata");
                Bundle publicPaths = new Bundle();
                publicPaths.putString("stream", "PASS native existing-session public thread and gallery metadata GETs; "
                        + "bounded public pics sample; no IDs/titles/bodies/media/account identifiers exported\n");
                PatchedditInstrumentation.instance.sendStatus(0, publicPaths);
            }
            boolean authenticated = loader.loadClass("app.morphe.extension.boost.oauth.OAuthTokenAccounts")
                    .getMethod("currentUsername").invoke(null) != null;
            Bundle result = new Bundle();
            result.putString("stream", "PASS native read-only live r/all JSON listing; "
                    + "AUTHENTICATED_SESSION_PRESENT=" + authenticated
                    + "; no response bodies, account identifiers or authorization headers exported\n");
            PatchedditInstrumentation.instance.sendStatus(0, result);
        } catch (Throwable failure) {
            while (failure.getCause() != null) failure = failure.getCause();
            String code = "unknown";
            var match = java.util.regex.Pattern.compile("(?i)HTTP(?:[ -]?status)?(?: code)?[: ]+([45][0-9]{2})")
                    .matcher(String.valueOf(failure.getMessage()));
            if (match.find()) code = match.group(1);
            throw new AssertionError("Native public listing failed: " + failure.getClass().getName()
                    + ", HTTP=" + code + " (private details withheld)");
        } finally {
            if (http != null && original != null) http.set(adapter, original);
        }
    }
    private static Object response(ClassLoader loader, Object request, int code, String mime, String text)
            throws Exception {
        Class<?> type = loader.loadClass("okhttp3.Response$Builder");
        Class<?> requestType = loader.loadClass("okhttp3.Request");
        Class<?> protocol = loader.loadClass("okhttp3.Protocol");
        Class<?> body = loader.loadClass("okhttp3.ResponseBody");
        Class<?> media = loader.loadClass("okhttp3.MediaType");
        Object builder = type.getConstructor().newInstance();
        type.getMethod("request", requestType).invoke(builder, request);
        type.getMethod("protocol", protocol).invoke(builder, protocol.getField("HTTP_1_1").get(null));
        type.getMethod("code", int.class).invoke(builder, code);
        type.getMethod("message", String.class).invoke(builder, "Synthetic fixture");
        type.getMethod("header", String.class, String.class).invoke(builder, "Content-Type", mime);
        type.getMethod("body", body).invoke(builder, body.getMethod("create", String.class, media)
                .invoke(null, text, media.getMethod("get", String.class).invoke(null, mime)));
        return type.getMethod("build").invoke(builder);
    }
    private static Field field(Class<?> owner, String name) throws Exception {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }
    private static Object call(Object object, String method) throws Exception {
        return object.getClass().getMethod(method).invoke(object);
    }
    private static Object onMain(java.util.concurrent.Callable<Object> work) throws Exception {
        FutureTask<Object> task = new FutureTask<>(work);
        PatchedditInstrumentation.instance.runOnMainSync(task);
        return task.get(20, TimeUnit.SECONDS);
    }
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
}

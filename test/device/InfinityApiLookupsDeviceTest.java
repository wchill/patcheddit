/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.patcheddit.fixture;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

public final class InfinityApiLookupsDeviceTest {
    private static final String BASE = "https://oauth.reddit.com";
    private static final String AUTH = "Bearer fixture-access-token";
    private static final String POST = "{\"kind\":\"t3\",\"data\":{\"id\":\"example\",\"name\":\"t3_example\"}}";
    private static final String COMMENT = "{\"kind\":\"t1\",\"data\":{\"id\":\"child\",\"name\":\"t1_child\","
            + "\"link_id\":\"t3_example\",\"parent_id\":\"t3_example\",\"depth\":0,\"replies\":\"\"}}";
    private static final String THREAD = "[" + listing(POST) + "," + listing(COMMENT) + "]";
    private static final String FAILED_GALLERY = "["
            + listing("{\"kind\":\"t3\",\"data\":{\"id\":\"galleryfixture\",\"name\":\"t3_galleryfixture\","
                + "\"gallery_data\":{\"items\":[{\"media_id\":\"morphefixture\"}]},"
                + "\"media_metadata\":{\"morphefixture\":{\"status\":\"failed\",\"m\":\"image/png\"}}}}")
            + "," + listing("") + "]";

    public static void run(Context context, Bundle args) throws Exception {
        check(context.getPackageName().startsWith("app.patcheddit.rollout."), "Requires a disposable Infinity APK");
        Fixture fixture = new Fixture(context.getClassLoader(), args.getString("stock", "plus"));
        fixture.verify();
        boolean synthetic = "true".equals(args.getString("synthetic"));
        if (synthetic || "true".equals(args.getString("archive"))) fixture.verifyArchive(synthetic);
    }

    // Stock names are fixture data; the production patch resolves the corresponding shapes.
    private static final class Fixture {
        final ClassLoader loader;
        final boolean legacy;
        final Class<?> clientType, callType, builderType, formType, requestType, responseType, bufferType, bodyType;
        final String execute, responseBody, responseCode, bodyString, requestMethod, requestHeaders, requestUrl, setHeader;
        final Method parseMediaType;
        final Object mediaTypeCompanion;
        final List<String> routes = new ArrayList<>();
        final Object client;
        boolean blockChildren = true, challenge;
        ArchivedCommentThread archive;
        Set<String> unavailable = Set.of();

        Fixture(ClassLoader loader, String stock) throws Exception {
            this.loader = loader;
            legacy = stock.equals("legacy-plus");
            boolean patreon = stock.equals("patreon");
            boolean plus835 = stock.equals("plus-835");
            clientType = type(legacy ? "cc.z" : patreon ? "df4" : plus835 ? "ij4" : "lj4");
            callType = type(legacy ? "hc.e" : patreon ? "pf5" : plus835 ? "wj5" : "zj5");
            builderType = type(legacy ? "cc.B$a" : patreon ? "bf5" : plus835 ? "ij5" : "lj5");
            formType = type(legacy ? "cc.s" : patreon ? "lf2" : "ki2");
            requestType = type(legacy ? "cc.B" : patreon ? "n7" : "p7");
            responseType = type(legacy ? "cc.D" : patreon ? "vn5" : plus835 ? "as5" : "ds5");
            bufferType = type(legacy ? "pc.d" : patreon ? "da0" : "ac0");
            bodyType = type(legacy ? "cc.E$a$a" : patreon ? "uf5" : plus835 ? "bk5" : "ek5");
            execute = legacy ? "c" : patreon ? "d" : "e";
            responseBody = legacy ? "u" : patreon ? "w" : "x";
            responseCode = legacy ? "r" : patreon ? "t" : "u";
            bodyString = legacy ? "G" : "l";
            requestMethod = legacy ? "b" : patreon ? "v" : plus835 ? "x" : "w";
            requestHeaders = legacy ? "c" : patreon ? "s" : "t";
            requestUrl = legacy ? "a" : "r";
            setHeader = legacy ? "e" : patreon ? "l" : "m";
            parseMediaType = type(legacy ? "cc.x$a" : patreon ? "bb0" : "oq2")
                    .getMethod(legacy ? "a" : patreon ? "s" : "L", String.class);
            mediaTypeCompanion = legacy ? type("cc.x").getField("e").get(null) : null;
            Class<?> interceptor = type(legacy ? "cc.w" : patreon ? "r53" : plus835 ? "b93" : "c93");
            Object transport = Proxy.newProxyInstance(loader, new Class<?>[]{interceptor}, (proxy, method, args) -> {
                if (method.getDeclaringClass() == Object.class) return "Infinity API fixture";
                Object request = legacy ? args[0].getClass().getMethod("d").invoke(args[0])
                        : args[0].getClass().getField("e").get(args[0]);
                return reply(request);
            });
            client = clientType.getConstructor().newInstance();
            var interceptors = clientType.getDeclaredField(legacy ? "q" : patreon ? "s" : "t");
            interceptors.setAccessible(true);
            interceptors.set(client, List.of(transport));
        }

        void verifyArchive(boolean synthetic) throws Exception {
            archive = synthetic ? ArchivedCommentThread.synthetic() : new ArchivedCommentThread();
            challenge = false;
            blockChildren = true;
            routes.clear();
            String more = "/api/morechildren.json?link_id=t3_" + ArchivedCommentThread.POST + "&children=";
            String parent = ArchivedCommentThread.DEEP_PARENT;
            String child = ArchivedCommentThread.DEEP_CHILD;
            JSONArray deep = things(request(more + child + "," + parent, null));
            check(deep.length() == 2 && deep.getJSONObject(0).getJSONObject("data").getString("id").equals(parent),
                    "Child requested first was emitted ahead of its parent");
            JSONObject reply = deep.getJSONObject(1).getJSONObject("data");
            check(reply.getString("id").equals(child) && reply.getString("parent_id").equals("t1_" + parent)
                    && reply.getInt("depth") == 29, "Deep reply lost its parent or depth");
            if (clientType.getName().equals("lj4")) verifyNativeTree(deep);

            routes.clear();
            String branch = ArchivedCommentThread.LATER;
            JSONArray ids = archive.childIds(branch);
            check(ids.length() > 20, "Archive no longer has a large enough expansion batch");
            List<String> children = new ArrayList<>();
            for (int i = 0; i < ids.length(); i++) children.add(ids.getString(i));
            JSONArray large = things(request(more + String.join(",", children), null));
            check(large.length() == children.size(), "Large expansion stopped early");
            check(routes.size() == children.size() + 2, "Fixture did not force one focused fetch per child");
            for (int i = 0; i < children.size(); i++) {
                JSONObject entry = large.getJSONObject(i);
                JSONObject data = entry.getJSONObject("data");
                check(entry.getString("kind").equals("t1") && data.getString("id").equals(children.get(i))
                        && data.getString("parent_id").equals("t1_" + branch),
                        "Large expansion emitted a misplaced comment or continuation");
            }

            check(request("/comments/" + ArchivedCommentThread.POST + ".json", null).code == 200,
                    "Could not prime continuations from the archived thread");
            String earlier = archive.childIds(ArchivedCommentThread.EARLIER).getString(0);
            String later = children.get(0);
            unavailable = Set.of(earlier, later);
            JSONArray partial = things(request(more + children.get(1) + "," + earlier + "," + later, null));
            check(partial.length() == 3, "Expected one comment and two continuations");
            assertContinuation(partial.getJSONObject(1), ArchivedCommentThread.EARLIER, earlier);
            assertContinuation(partial.getJSONObject(2), ArchivedCommentThread.LATER, later);
            unavailable = Set.of();
            JSONArray retried = things(request(more + earlier, null));
            check(retried.length() == 1 && retried.getJSONObject(0).getJSONObject("data")
                    .getString("parent_id").equals("t1_" + ArchivedCommentThread.EARLIER),
                    "Retried continuation lost its parent");
        }

        private void verifyNativeTree(JSONArray things) throws Exception {
            var posted = new AtomicReference<Runnable>();
            var ready = new CountDownLatch(1);
            Handler handler = new Handler(Looper.getMainLooper()) {
                @Override public void dispatchMessage(Message message) {
                    posted.set(message.getCallback());
                    ready.countDown();
                }
            };
            String payload = new JSONObject().put("json", new JSONObject().put("data",
                    new JSONObject().put("things", things))).toString();
            // Capture the real parser's result before its callback reaches an app-owned screen.
            Runnable parser = (Runnable) type("mu4")
                    .getConstructor(String.class, boolean.class, Handler.class, Object.class, byte.class)
                    .newInstance(payload, true, handler, null, (byte) 0);
            parser.run();
            check(ready.await(5, TimeUnit.SECONDS) && posted.get() != null, "Native comment parser did not complete");
            Class<?> model = type("xp0");
            Method find = type("yc0").getMethod("q", String.class, ArrayList.class);
            for (var field : posted.get().getClass().getDeclaredFields()) {
                field.setAccessible(true);
                Object value = field.get(posted.get());
                if (!(value instanceof ArrayList<?> roots) || roots.size() != 1
                        || !model.isInstance(roots.get(0))) continue;
                Object parent = find.invoke(null, "t1_" + ArchivedCommentThread.DEEP_PARENT, roots);
                Object child = find.invoke(null, "t1_" + ArchivedCommentThread.DEEP_CHILD, roots);
                check(parent == roots.get(0) && child != null && child != parent,
                        "Native parser did not attach the child to its parent");
                check(model.getField("K").getInt(parent) == 28 && model.getField("K").getInt(child) == 29,
                        "Native comment models lost their nesting depths");
                return;
            }
            throw new AssertionError("Native parser emitted separate roots or rejected the comment payload");
        }

        private void assertContinuation(JSONObject entry, String parent, String child) throws Exception {
            JSONObject data = entry.getJSONObject("data");
            JSONArray ids = data.getJSONArray("children");
            check(entry.getString("kind").equals("more") && data.getString("parent_id").equals("t1_" + parent)
                    && ids.length() == 1 && ids.getString(0).equals(child), "Continuation assigned to the wrong branch");
        }

        private JSONArray things(Reply response) throws Exception {
            check(response.code == 200, "Archived expansion failed: " + response.code);
            return new JSONObject(response.text).getJSONObject("json").getJSONObject("data").getJSONArray("things");
        }

        void verify() throws Exception {
            String byId = "/by_id/t3_example.json";
            String focus = "/comments/example.json";
            check(request(byId, null).code == 200, "Blocked by_id didn't recover");
            check(routes.equals(List.of("GET " + byId, "GET " + focus)), "Wrong by_id request sequence: " + routes);
            routes.clear();
            Reply post = request("/api/info.json?raw_json=1", form(List.of("id"), List.of("t3_example")));
            check(post.code == 200 && children(post).getJSONObject(0).getJSONObject("data")
                    .getString("name").equals("t3_example"), "Native Retrofit form didn't recover the post");
            check(routes.equals(List.of("POST /api/info.json", "GET " + focus)), "Wrong info request sequence: " + routes);

            check(request(focus, null).text.equals(THREAD), "Context indexing consumed a native response body");
            routes.clear();
            Reply comment = request("/api/info.json?id=t1_child", null);
            check(comment.code == 200 && children(comment).getJSONObject(0).getJSONObject("data")
                    .getString("name").equals("t1_child"), "Comment lookup didn't use observed thread context");
            check(routes.equals(List.of("GET /api/info.json", "GET /comments/example/comment/child.json")),
                    "Wrong comment lookup sequence: " + routes);

            String more = "/api/morechildren.json";
            routes.clear();
            Reply children = request(more, form(List.of("link_id", "children"), List.of("t3_example", "child")));
            check(children.code == 200 && new JSONObject(children.text).getJSONObject("json").getJSONObject("data")
                    .getJSONArray("things").getJSONObject(0).getJSONObject("data").getString("name").equals("t1_child"),
                    "Morechildren fallback didn't produce Infinity's native response shape");
            check(routes.equals(List.of("POST " + more, "GET /comments/example/comment/child.json")),
                    "Wrong morechildren sequence: " + routes);

            routes.clear();
            blockChildren = false;
            check(request(more + "?link_id=t3_example&children=child", null).text.equals("{\"json\":{\"native\":true}}")
                    && routes.equals(List.of("GET " + more)), "Working morechildren request was replaced");
            challenge = true;
            routes.clear();
            check(request(byId, null).code == 403 && routes.equals(List.of("GET " + byId)),
                    "An actual OAuth challenge must not be retried");

            var cdnRequests = new ArrayList<String>();
            interceptGalleryCdn(cdnRequests);
            Reply gallery = request("/comments/galleryfixture.json", null);
            JSONObject galleryPost = new org.json.JSONArray(gallery.text).getJSONObject(0).getJSONObject("data")
                    .getJSONArray("children").getJSONObject(0).getJSONObject("data");
            JSONObject source = galleryPost.getJSONObject("media_metadata").getJSONObject("morphefixture").getJSONObject("s");
            check(gallery.code == 200 && source.getInt("x") == 80 && source.getInt("y") == 40
                            && source.getString("u").equals("https://i.redd.it/morphefixture.png"),
                    "Infinity did not receive displayable gallery metadata");
            check(cdnRequests.equals(List.of("https://i.redd.it/morphefixture.png")),
                    "The native gallery response made unexpected CDN requests");
        }

        private Class<?> type(String name) throws ClassNotFoundException { return loader.loadClass(name); }

        private void interceptGalleryCdn(List<String> requests) throws Exception {
            String http = "app.morphe.extension.shared.http.libraries.okhttp3.";
            Class<?> interceptor = type(http + "Interceptor");
            Class<?> chain = type(http + "Interceptor$Chain");
            Class<?> requestType = type(http + "Request");
            Class<?> mediaType = type(http + "MediaType");
            Class<?> bodyType = type(http + "ResponseBody");
            Class<?> protocol = type(http + "Protocol");
            Class<?> builderType = type(http + "Response$Builder");
            byte[] png;
            Bitmap bitmap = Bitmap.createBitmap(80, 40, Bitmap.Config.ARGB_8888);
            try (ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, bytes), "Could not make fixture image");
                png = bytes.toByteArray();
            } finally {
                bitmap.recycle();
            }
            Object fake = Proxy.newProxyInstance(loader, new Class<?>[]{interceptor}, (proxy, method, args) -> {
                if (method.getDeclaringClass() == Object.class) return "Infinity gallery fixture";
                Object request = chain.getMethod("request").invoke(args[0]);
                check("GET".equals(requestType.getMethod("method").invoke(request)), "Missing gallery range GET");
                Method header = requestType.getMethod("header", String.class);
                check("bytes=0-65535".equals(header.invoke(request, "Range"))
                                && header.invoke(request, "Authorization") == null && header.invoke(request, "Cookie") == null,
                        "Unbounded or credentialed gallery request");
                requests.add(requestType.getMethod("url").invoke(request).toString());
                Object builder = builderType.getConstructor().newInstance();
                builderType.getMethod("request", requestType).invoke(builder, request);
                builderType.getMethod("code", int.class).invoke(builder, 206);
                builderType.getMethod("message", String.class).invoke(builder, "Partial Content");
                builderType.getMethod("protocol", protocol).invoke(builder, protocol.getField("HTTP_1_1").get(null));
                builderType.getMethod("body", bodyType).invoke(builder, bodyType.getMethod("create", byte[].class, mediaType)
                        .invoke(null, png, mediaType.getMethod("get", String.class).invoke(null, "image/png")));
                return builderType.getMethod("build").invoke(builder);
            });
            var instance = type("app.morphe.extension.shared.fixes.api.FailedGalleryMetadataPatch$LegacyClient")
                    .getDeclaredField("INSTANCE");
            instance.setAccessible(true);
            Object cdn = instance.get(null);
            var interceptors = cdn.getClass().getDeclaredField("interceptors");
            interceptors.setAccessible(true);
            interceptors.set(cdn, List.of(fake));
        }

        private Object form(List<String> names, List<String> values) throws Exception {
            Class<?> lists = legacy ? List.class : ArrayList.class;
            return formType.getConstructor(lists, lists)
                    .newInstance(new ArrayList<>(names), new ArrayList<>(values));
        }

        private Reply request(String path, Object form) throws Exception {
            Object builder = builderType.getConstructor().newInstance();
            builderType.getMethod(legacy ? "k" : "s", String.class).invoke(builder, BASE + path);
            builderType.getMethod(setHeader, String.class, String.class).invoke(builder, "Authorization", AUTH);
            if (form != null) {
                builderType.getMethod(legacy ? "g" : "o", String.class, formType.getSuperclass())
                        .invoke(builder, "POST", form);
                builderType.getMethod(setHeader, String.class, String.class).invoke(builder, "Content-Type",
                        "application/x-www-form-urlencoded");
            }
            Object nativeRequest = builderType.getMethod(legacy ? "b" : "c").invoke(builder);
            Object call = legacy ? callType.getConstructor(clientType, requestType, boolean.class)
                    .newInstance(client, nativeRequest, false)
                    : callType.getConstructor(clientType, requestType).newInstance(client, nativeRequest);
            Object result = callType.getMethod(execute).invoke(call);
            Object body = responseType.getField(responseBody).get(result);
            return new Reply(responseType.getField(responseCode).getInt(result),
                    (String) bodyType.getSuperclass().getMethod(bodyString).invoke(body));
        }

        private Object reply(Object request) throws Exception {
            String url = requestType.getField(requestUrl).get(request).toString();
            String path = android.net.Uri.parse(url).getPath();
            String method = (String) requestType.getField(requestMethod).get(request);
            var constructor = Arrays.stream(responseType.getConstructors())
                    .filter(c -> c.getParameterCount() == 13).findFirst().orElseThrow();
            Class<?> headers = constructor.getParameterTypes()[5];
            Method header = Arrays.stream(headers.getMethods()).filter(m -> m.getReturnType() == String.class
                    && Arrays.equals(m.getParameterTypes(), new Class<?>[]{String.class})).findFirst().orElseThrow();
            Object headersIn = requestType.getField(requestHeaders).get(request);
            check(AUTH.equals(header.invoke(headersIn, "Authorization")), "Native retry dropped the bearer");
            if ("GET".equals(method)) check(header.invoke(headersIn, "Content-Type") == null,
                    "Retry leaked the POST body headers");
            routes.add(method + " " + path);
            boolean more = path.equals("/api/morechildren.json");
            boolean blocked = path.startsWith("/by_id/") || path.equals("/api/info.json") || (more && blockChildren);
            String text = blocked ? "network security block" : more ? "{\"json\":{\"native\":true}}"
                    : path.equals("/comments/galleryfixture.json") ? FAILED_GALLERY : THREAD;
            String archiveFocus = "/comments/" + ArchivedCommentThread.POST + "/comment/";
            boolean transientError = false;
            if (archive != null && path.startsWith(archiveFocus)) {
                String id = path.substring(archiveFocus.length(), path.length() - ".json".length());
                transientError = unavailable.contains(id);
                text = transientError ? "{}" : "[" + listing(POST) + "," + listing(archive.withoutReplies(id).toString()) + "]";
            } else if (archive != null && path.equals("/comments/" + ArchivedCommentThread.POST + ".json")) {
                text = "[" + listing(POST) + "," + ArchivedCommentThread.listing(archive.initial) + "]";
            }
            String mime = blocked ? "text/html" : "application/json";
            byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
            Object buffer = bufferType.getConstructor().newInstance();
            bufferType.getMethod("write", byte[].class).invoke(buffer, bytes);
            Object type = parseMediaType.invoke(mediaTypeCompanion, mime);
            var bodyConstructor = bodyType.getConstructors()[0];
            Object body = legacy ? bodyConstructor.newInstance(type, (long) bytes.length, buffer)
                    : bodyConstructor.newInstance(type, (long) bytes.length, buffer, (byte) 1);
            Object protocol = Arrays.stream(constructor.getParameterTypes()[1].getEnumConstants())
                    .filter(p -> p.toString().equals("http/1.1")).findFirst().orElseThrow();
            String[] pairs = blocked && challenge
                    ? new String[]{"Content-Type", mime, "WWW-Authenticate", "Bearer error=\"invalid_token\""}
                    : new String[]{"Content-Type", mime};
            var headersConstructor = headers.getDeclaredConstructor(String[].class);
            headersConstructor.setAccessible(true);
            Object headersOut = headersConstructor.newInstance((Object) pairs);
            return constructor.newInstance(request, protocol, blocked ? "Forbidden" : transientError ? "Unavailable" : "OK",
                    blocked ? 403 : transientError ? 503 : 200,
                    null, headersOut, body, null, null, null, 0L, 0L, null);
        }
    }

    private record Reply(int code, String text) {}

    private static org.json.JSONArray children(Reply reply) throws Exception {
        return new JSONObject(reply.text).getJSONObject("data").getJSONArray("children");
    }

    private static String listing(String items) {
        return "{\"kind\":\"Listing\",\"data\":{\"children\":[" + items + "],\"before\":null,\"after\":null}}";
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}

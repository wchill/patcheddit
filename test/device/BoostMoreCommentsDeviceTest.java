/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.patcheddit.fixture;

import android.content.Context;
import android.os.Bundle;

import org.json.JSONArray;
import org.json.JSONObject;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

public final class BoostMoreCommentsDeviceTest {
    private static final String PREFIX = "com.rubenmayayo.reddit.";

    public static void run(Context context, Bundle args) throws Exception {
        check(context.getPackageName().equals("com.rubenmayayo.reddit")
                        || context.getPackageName().startsWith("app.patcheddit.rollout."),
                "Requires a patched Boost APK");
        ArchivedCommentThread thread = new ArchivedCommentThread();
        FutureTask<Void> test = new FutureTask<>(() -> {
            new Fixture(context.getClassLoader(), thread).verify();
            return null;
        });
        PatchedditInstrumentation.instance.runOnMainSync(test);
        test.get(25, TimeUnit.SECONDS);
    }

    private static final class Fixture {
        final ArchivedCommentThread thread;
        final ClassLoader loader;
        final Class<?> moreType, nodeType, listingType, sortType;
        final Field id, depth, rowsField;
        final Method fromString, format, finish;
        final Object fragment;

        Fixture(ClassLoader loader, ArchivedCommentThread thread) throws Exception {
            this.loader = loader;
            this.thread = thread;
            moreType = type(PREFIX + "models.reddit.LoadMoreModel");
            id = moreType.getField("b");
            depth = moreType.getField("R");
            nodeType = type("net.dean.jraw.models.CommentNode");
            listingType = type("net.dean.jraw.models.Listing");
            sortType = type("net.dean.jraw.models.CommentSort");
            fromString = type("net.dean.jraw.util.JrawUtils").getMethod("fromString", String.class);
            format = type("hz").getMethod("e", nodeType);
            Class<?> fragmentType = type(PREFIX + "ui.comments.CommentsFragment");
            fragment = fragmentType.getConstructor().newInstance();
            rowsField = field(fragmentType, "B");
            Class<?> adapterType = type(fragmentType.getName() + "$m");
            var adapter = adapterType.getDeclaredConstructor(fragmentType, type("f41"));
            adapter.setAccessible(true);
            field(fragmentType, "C").set(fragment, adapter.newInstance(fragment, null));
            finish = fragmentType.getMethod("patchedditInsertReplies", type("bx"), moreType, ArrayList.class);
        }

        void verify() throws Exception {
            ArrayList<Object> rows = render(thread.initial);
            rowsField.set(fragment, rows);
            Object earlier = placeholder(rows, ArchivedCommentThread.EARLIER);
            Object later = placeholder(rows, ArchivedCommentThread.LATER);
            int originallyLater = rows.indexOf(later);
            check(rows.indexOf(earlier) < originallyLater, "Archived branches are out of order");
            ArrayList<Object> first = expansion(ArchivedCommentThread.EARLIER, 2);
            ArrayList<Object> second = expansion(ArchivedCommentThread.LATER, 1);
            Object firstReply = first.get(0);
            Object nextEarlier = first.get(first.size() - 1);
            Object secondReply = second.get(0);
            Object nextLater = second.get(second.size() - 1);
            // Return the first request while the second still holds its old adapter position.
            finish.invoke(null, fragment, earlier, first);
            int movedLater = identityIndex(rows, later);
            check(movedLater == originallyLater + 2 && identityIndex(rows, nextEarlier) >= 0
                    && identityIndex(rows, firstReply) >= 0, "First page did not preserve its continuation");
            Object wrongRow = rows.get(originallyLater);
            finish.invoke(null, fragment, later, second);
            check(rows.get(originallyLater) == wrongRow, "Second page overwrote the row at its stale position");
            check(rows.get(movedLater) == secondReply && rows.get(movedLater + 1) == nextLater
                    && identityIndex(rows, later) < 0 && depth.getInt(secondReply) == 1,
                    "Second page did not replace its own placeholder with the reply and continuation");

            ArrayList<Object> refreshed = render(thread.initial);
            Object equivalent = placeholder(refreshed, ArchivedCommentThread.LATER);
            check(equivalent != later && equivalent.equals(later), "Expected a new but equal placeholder");
            rowsField.set(fragment, refreshed);
            var before = new ArrayList<>(refreshed);
            finish.invoke(null, fragment, later, expansion(ArchivedCommentThread.LATER, 1));
            check(refreshed.size() == before.size(), "A stale result changed the refreshed thread's size");
            for (int i = 0; i < before.size(); i++) {
                check(refreshed.get(i) == before.get(i), "A stale result changed a refreshed row");
            }
        }

        ArrayList<Object> expansion(String parent, int count) throws Exception {
            JSONArray ids = thread.childIds(parent);
            JSONArray children = new JSONArray();
            for (int i = 0; i < count; i++) children.put(thread.withoutReplies(ids.getString(i)));
            JSONArray remaining = new JSONArray();
            for (int i = count; i < ids.length(); i++) remaining.put(ids.getString(i));
            JSONObject more = new JSONObject(thread.placeholders.get("t1_" + parent).toString());
            // Keep Reddit's estimate unchanged to exercise an equal replacement placeholder.
            more.getJSONObject("data").put("children", remaining);
            children.put(more);

            JSONObject branch = thread.withoutReplies(parent);
            branch.getJSONObject("data").put("replies", ArchivedCommentThread.listing(children));
            ArrayList<Object> result = render(new JSONArray().put(branch));
            check(parent.equals(id.get(result.remove(0))), "Native formatter lost the branch root");
            check(result.size() == count + 1 && moreType.isInstance(result.get(result.size() - 1)),
                    "Native formatter did not render the archived expansion");
            return result;
        }

        @SuppressWarnings("unchecked")
        ArrayList<Object> render(JSONArray comments) throws Exception {
            Object data = fromString.invoke(null, ArchivedCommentThread.listing(comments).getJSONObject("data").toString());
            Object listing = listingType.getConstructor(type("com.fasterxml.jackson.databind.JsonNode"), Class.class)
                    .newInstance(data, type("net.dean.jraw.models.Comment"));
            Object root = nodeType.getConstructor(String.class, List.class,
                            type("net.dean.jraw.models.MoreChildren"), sortType)
                    .newInstance("t3_" + ArchivedCommentThread.POST, listingType.getMethod("getChildren").invoke(listing),
                            listingType.getMethod("getMoreChildren").invoke(listing), sortType.getField("NEW").get(null));
            return (ArrayList<Object>) format.invoke(null, root);
        }

        Object placeholder(List<Object> rows, String parent) throws Exception {
            for (Object row : rows) if (moreType.isInstance(row) && parent.equals(id.get(row))) return row;
            throw new AssertionError("Native formatter omitted placeholder " + parent);
        }

        Class<?> type(String name) throws Exception { return loader.loadClass(name); }
    }

    private static Field field(Class<?> type, String name) throws Exception {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static int identityIndex(List<?> rows, Object item) {
        for (int i = 0; i < rows.size(); i++) if (rows.get(i) == item) return i;
        return -1;
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}

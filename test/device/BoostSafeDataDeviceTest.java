/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.patcheddit.fixture;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.DatabaseUtils;
import android.database.sqlite.SQLiteDatabase;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONObject;
import org.json.JSONArray;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import java.util.LinkedHashMap;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Exercises production data helpers using only fixture-owned state in the normal app. */
@SuppressWarnings("deprecation")
public final class BoostSafeDataDeviceTest {
    private static final String LOCK = "pref_patcheddit_mature_content_lock";
    private static final String OAUTH = "app.morphe.extension.boost.oauth.";
    private static final String ME = "{\"name\":\"Fixture_User\"}";
    private static final String REFRESHED = "{\"access_token\":\"fixture-fresh-access\","
            + "\"token_type\":\"bearer\",\"scope\":\"identity read\",\"expires_in\":3600}";
    private static Activity recordActivity;
    private static LinearLayout recordRows;

    public static void run(Context context, Bundle args) throws Exception {
        check(context.getPackageName().equals("com.rubenmayayo.reddit"), "Requires the normal Boost package");
        SharedPreferences live = PreferenceManager.getDefaultSharedPreferences(context);
        Map<String, ?> before = live.getAll();
        boolean locked = live.getBoolean(LOCK, false);
        status("NSFW_LOCKED=" + locked + " (read only)");
        if ("read-state".equals(args.getString("phase"))) return;
        if ("cleanup-fixtures".equals(args.getString("phase"))) {
            cleanupFixtures(context);
            return;
        }
        if ("finalize-checkpoints".equals(args.getString("phase"))) {
            check(!locked, "The real NSFW lock must remain disabled");
            Bundle baseline = new Bundle(); baseline.putString("phase", "verify-post-state");
            run(context, baseline);
            Bundle verify = new Bundle(); verify.putString("phase", "verify-account-state");
            run(context, verify);
            for (String name : List.of("pre-upgrade", "post-upgrade")) {
                Files.delete(new File(context.getNoBackupFilesDir(), "patcheddit-device-" + name + ".json").toPath());
            }
            status("Private checkpoints removed after successful account/profile/override verification");
            return;
        }
        if ("verify-account-state".equals(args.getString("phase"))) {
            JSONObject initial = new JSONObject(Files.readString(new File(context.getNoBackupFilesDir(),
                    "patcheddit-device-pre-upgrade.json").toPath()));
            boolean rowsPreserved = initial.getLong("accountRows") == accountRows(context);
            JSONObject saved = initial.getJSONObject("preferences");
            boolean selectedPreserved = !saved.has("last_profile") ? !live.contains("last_profile")
                    : saved.getJSONObject("last_profile").get("value").toString()
                    .equals(String.valueOf(live.getAll().get("last_profile")));
            boolean overridesPreserved = true;
            String[] keys = {"pref_dev_reddit_client_id", "pref_dev_reddit_redirect_url", "pref_dev_reddit_user_agent"};
            String[] placeholders = {"fixture", "http://localhost", "android:fixture:1"};
            for (int i = 0; i < keys.length; i++) {
                boolean same = !saved.has(keys[i]) ? !live.contains(keys[i])
                        : saved.getJSONObject(keys[i]).get("value").toString()
                        .equals(String.valueOf(live.getAll().get(keys[i])));
                overridesPreserved &= same;
                status(keys[i] + "_IS_FIXTURE_PLACEHOLDER=" + placeholders[i].equals(live.getString(keys[i], "")));
            }
            status("SAVED_ACCOUNTS_PRESENT=" + (accountRows(context) > 0)
                    + "; ACCOUNT_ROWS_PRESERVED=" + rowsPreserved
                    + "; SELECTED_PROFILE_PRESERVED=" + selectedPreserved
                    + "; OAUTH_OVERRIDES_PRESERVED=" + overridesPreserved);
            check(rowsPreserved && selectedPreserved && overridesPreserved, "Native account state differs from pre-upgrade checkpoint");
            return;
        }
        if ("capture-state".equals(args.getString("phase"))
                || "restore-state".equals(args.getString("phase"))
                || "verify-post-state".equals(args.getString("phase"))) {
            checkpoint(context, args);
            return;
        }
        long accounts = accountRows(context);
        ClassLoader loader = context.getClassLoader();
        try (Scope scope = new Scope(context)) {
            String recorded = args.getString("case");
            check(recorded == null || List.of("22-full-backup", "23-oauth-validation", "25-log-reports",
                    "26-nsfw-filtering").contains(recorded), "Unknown isolated data case");
            if ("true".equals(args.getString("record"))) openRecording(context, recorded);
            if (recorded == null || recorded.equals("26-nsfw-filtering")) {
                verifyRealLockConfirmationCancellation(context);
                verifyLock(loader, scope);
            }
            if (recorded == null || recorded.equals("22-full-backup")) {
                verifyPrivateRealBackupExport(loader, context);
                verifyBackup(loader, scope);
                if (recorded != null) backupMenus(context);
            }
            if (recorded == null || recorded.equals("23-oauth-validation")) {
                verifyPrivateRealTokenExport(loader);
                verifyOAuth(loader);
            }
            if (recorded == null || recorded.equals("25-log-reports")) verifyReports(loader, scope);
            check(before.equals(live.getAll()), "A live preference changed during isolated data tests");
            check(accounts == accountRows(context), "The live account row count changed");
            status(recorded == null
                    ? "PASS isolated lock activation/restore, backup round-trip, OAuth validation and report deletion"
                    : "PASS isolated " + recorded + "; other data cases were not run in this invocation");
            if (recorded == null && "true".equals(args.getString("display"))) display(context, locked);
        } finally {
            if (recordActivity != null) {
                FutureTask<Void> finish = new FutureTask<>(() -> { recordActivity.finish(); return null; });
                PatchedditInstrumentation.instance.runOnMainSync(finish);
                finish.get(10, TimeUnit.SECONDS);
                recordActivity = null;
                recordRows = null;
            }
            check(before.equals(live.getAll()), "Live preferences were not preserved");
            check(accounts == accountRows(context), "Live account rows were not preserved");
        }
    }

    private static void verifyRealLockConfirmationCancellation(Context context) throws Exception {
        SharedPreferences live = PreferenceManager.getDefaultSharedPreferences(context);
        Map<String, ?> before = live.getAll();
        Class<?> lock = context.getClassLoader().loadClass("app.morphe.extension.shared.settings.MatureContentLock");
        check(!(Boolean) lock.getMethod("isLocked", Context.class).invoke(null, context),
                "The real lock is already active; refusing the unlocked-only cancellation case");
        android.app.Application app = (android.app.Application) context.getApplicationContext();
        android.app.Application.ActivityLifecycleCallbacks privacy = new android.app.Application.ActivityLifecycleCallbacks() {
            public void onActivityCreated(Activity a, Bundle state) {
                if (!a.getClass().getName().equals("app.morphe.extension.shared.settings.MorpheSettingsActivity")) return;
                TextView cover = new TextView(a);
                cover.setText("Public fixture: 26-nsfw-filtering\nReal confirmation: activation is USER_SKIPPED\nOnly Cancel is exercised; activation button disabled by fixture");
                cover.setTextSize(20); cover.setTextColor(android.graphics.Color.BLACK);
                cover.setBackgroundColor(android.graphics.Color.WHITE); cover.setPadding(24, 80, 24, 24);
                ((android.view.ViewGroup) a.getWindow().getDecorView()).addView(cover,
                        new android.view.ViewGroup.LayoutParams(-1, -1));
                cover.setElevation(100000f);
            }
            public void onActivityStarted(Activity a) {}
            public void onActivityResumed(Activity a) {}
            public void onActivityPaused(Activity a) {}
            public void onActivityStopped(Activity a) {}
            public void onActivitySaveInstanceState(Activity a, Bundle b) {}
            public void onActivityDestroyed(Activity a) {}
        };
        app.registerActivityLifecycleCallbacks(privacy);
        android.preference.PreferenceActivity activity = null;
        try {
            activity = (android.preference.PreferenceActivity) PatchedditInstrumentation.instance.startActivitySync(
                    new Intent().setClassName(context, "app.morphe.extension.shared.settings.MorpheSettingsActivity")
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            android.preference.PreferenceActivity host = activity;
            FutureTask<android.app.AlertDialog> show = new FutureTask<>(() -> {
                android.preference.CheckBoxPreference entry = (android.preference.CheckBoxPreference)
                        host.findPreference("morphe_enable_mature_content_lock");
                check(entry != null && !entry.isChecked(), "Native unlocked confirmation preference absent");
                check(!entry.getOnPreferenceChangeListener().onPreferenceChange(entry, true),
                        "Confirmation changed the real setting before acceptance");
                Field dialog = host.getClass().getDeclaredField("visibleDialog"); dialog.setAccessible(true);
                android.app.AlertDialog shown = (android.app.AlertDialog) dialog.get(host);
                check(shown != null && shown.isShowing(), "Real opt-in confirmation was not shown");
                shown.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setEnabled(false);
                return shown;
            });
            PatchedditInstrumentation.instance.runOnMainSync(show);
            android.app.AlertDialog dialog = show.get(10, TimeUnit.SECONDS);
            if (recordActivity != null) Thread.sleep(3500);
            FutureTask<Void> cancel = new FutureTask<>(() -> {
                dialog.getButton(android.content.DialogInterface.BUTTON_NEGATIVE).performClick();
                return null;
            });
            PatchedditInstrumentation.instance.runOnMainSync(cancel); cancel.get(10, TimeUnit.SECONDS);
            PatchedditInstrumentation.instance.waitForIdleSync();
            check(!(Boolean) lock.getMethod("isLocked", Context.class).invoke(null, context),
                    "Cancelling changed the real NSFW lock");
            status("PASS real opt-in confirmation shown/cancelled; activation button disabled; permanent activation USER_SKIPPED");
        } finally {
            app.unregisterActivityLifecycleCallbacks(privacy);
            if (activity != null) {
                Activity host = activity;
                FutureTask<Void> finish = new FutureTask<>(() -> { host.finish(); return null; });
                PatchedditInstrumentation.instance.runOnMainSync(finish); finish.get(10, TimeUnit.SECONDS);
            }
            SharedPreferences.Editor restore = live.edit();
            Set<String> keys = new HashSet<>(before.keySet()); keys.addAll(live.getAll().keySet());
            for (String key : keys) {
                if (!key.startsWith("morphe")) continue;
                Object value = before.get(key);
                if (value == null) restore.remove(key);
                else if (value instanceof Boolean) restore.putBoolean(key, (Boolean) value);
                else if (value instanceof Integer) restore.putInt(key, (Integer) value);
                else if (value instanceof Long) restore.putLong(key, (Long) value);
                else if (value instanceof Float) restore.putFloat(key, (Float) value);
                else if (value instanceof Set<?>) {
                    Set<String> strings = new HashSet<>();
                    for (Object item : (Set<?>) value) strings.add((String) item);
                    restore.putStringSet(key, strings);
                } else restore.putString(key, (String) value);
            }
            check(restore.commit(), "Could not roll back preference-inflation defaults");
        }
    }

    private static void cleanupFixtures(Context context) throws Exception {
        long start = new File(context.getNoBackupFilesDir(), "patcheddit-device-pre-upgrade.json").lastModified();
        check(start > 0, "Private baseline timestamp unavailable; refusing fixture cleanup");
        int cacheRows = 0, exceptionReports = 0, crashReports = 0;
        File ledger = new File(context.getNoBackupFilesDir(), "patcheddit-archive-fixture-keys.json");
        JSONArray ids = ledger.isFile() ? new JSONArray(Files.readString(ledger.toPath())) : new JSONArray();
        File database = context.getDatabasePath("undelete_cache.db");
        if (database.isFile()) {
            try (SQLiteDatabase db = SQLiteDatabase.openDatabase(database.getPath(), null, SQLiteDatabase.OPEN_READWRITE)) {
                db.beginTransaction();
                try {
                    for (int i = 0; i < ids.length(); i++) {
                        String id = ids.getString(i);
                        check(id.matches("Zp[0-9a-f]{5}"), "Unexpected archive fixture key; refusing cleanup");
                        cacheRows += db.delete("cache_entries",
                                "cache_name IN ('Imgur','WaybackMachine','RedditSubmissions','RedditComments')"
                                        + " AND cache_key LIKE ?", new String[]{"%" + id + "%"});
                    }
                    cacheRows += db.delete("cache_entries", "cache_name = ? AND cache_key LIKE ?",
                            new String[]{"UserCategories", "%127.0.0.1:18765/%"});
                    db.setTransactionSuccessful();
                } finally { db.endTransaction(); }
            }
        }
        ClassLoader loader = context.getClassLoader();
        Class<?> hook = loader.loadClass("app.morphe.extension.shared.debug.ExceptionHook");
        Object store = hook.getMethod("getLogStore", Context.class).invoke(null, context);
        Class<?> reportType = loader.loadClass("app.morphe.extension.shared.debug.ExceptionLogStore$Report");
        while (true) {
            boolean removed = false;
            for (Object report : (List<?>) store.getClass().getMethod("reports").invoke(store)) {
                String timestamp = (String) reportType.getField("timestamp").get(report);
                if (java.time.Instant.parse(timestamp).toEpochMilli() < start) continue;
                String details = (String) reportType.getMethod("details", int.class).invoke(report, 18000);
                if (ownedFailure(details)) {
                    check((Boolean) store.getClass().getMethod("deleteReport", reportType).invoke(store, report),
                            "Diagnostic log changed during selected-report cleanup");
                    exceptionReports++; removed = true; break;
                }
            }
            if (!removed) break;
        }
        Class<?> fatal = loader.loadClass("app.morphe.extension.shared.debug.FatalCrashLogs");
        Class<?> entryType = loader.loadClass("app.morphe.extension.shared.debug.FatalCrashLogs$Entry");
        Object listing = fatal.getMethod("list", Context.class).invoke(null, context);
        for (Object entry : (List<?>) listing.getClass().getField("entries").get(listing)) {
            android.net.Uri uri = (android.net.Uri) entryType.getField("uri").get(entry);
            long modified = 0;
            if ("file".equals(uri.getScheme())) modified = new File(uri.getPath()).lastModified();
            else {
                try (var cursor = context.getContentResolver().query(uri,
                        new String[]{android.provider.MediaStore.MediaColumns.DATE_MODIFIED}, null, null, null)) {
                    if (cursor != null && cursor.moveToFirst()) modified = cursor.getLong(0) * 1000;
                }
            }
            if (modified < start) continue;
            Object preview = fatal.getMethod("preview", Context.class, android.net.Uri.class, int.class)
                    .invoke(null, context, uri, 262144);
            String details = (String) preview.getClass().getField("text").get(preview);
            if (ownedFailure(details)) {
                fatal.getMethod("delete", Context.class, entryType).invoke(null, context, entry);
                crashReports++;
            }
        }
        Files.deleteIfExists(ledger.toPath());
        Files.deleteIfExists(new File(context.getExternalFilesDir(null), "patcheddit-nav-watchdog.txt").toPath());
        Files.deleteIfExists(new File(context.getExternalFilesDir(null), "patcheddit-extra-watchdog.txt").toPath());
        File[] cacheFiles = context.getCacheDir().listFiles();
        int ownedFiles = 0, ownedStores = 0;
        if (cacheFiles != null) for (File file : cacheFiles)
            if (file.lastModified() >= start && file.getName().matches(
                    "patcheddit-native-upload-[0-9a-f-]{36}\\.png")) {
                check(file.delete(), "Could not remove owned generated upload file"); ownedFiles++;
            }
        File[] preferenceFiles = new File(context.getApplicationInfo().dataDir, "shared_prefs").listFiles();
        if (preferenceFiles != null) for (File file : preferenceFiles)
            if (file.lastModified() >= start && file.getName().matches(
                    "patcheddit_native_ui_[A-Za-z0-9_]+_[0-9a-f-]{36}\\.xml")) {
                check(context.deleteSharedPreferences(file.getName().replaceFirst("\\.xml$", "")),
                        "Could not remove owned crashed-fixture preference store"); ownedStores++;
            }
        status("Removed only task-identified cache rows=" + cacheRows + ", exception reports="
                + exceptionReports + ", fatal reports=" + crashReports + ", upload files=" + ownedFiles
                + ", crashed-fixture preference stores=" + ownedStores + "; FATAL_SCAN_INCOMPLETE="
                + listing.getClass().getField("incomplete").get(listing) + "; user diagnostics/cache retained");
    }

    private static boolean ownedFailure(String details) {
        return details.contains("app.patcheddit.fixture.")
                || (details.contains("NoSuchFieldError") && details.contains("La93") && details.contains("c23.g"))
                || (details.contains("IllegalAccessError") && details.contains("mRecyclerView")
                    && details.contains("BoostFilteredPageAutoLoad"))
                || (details.contains("ClassCastException") && details.contains("Integer cannot be cast to java.lang.String")
                    && details.contains("GalleryActivity"));
    }

    private static void checkpoint(Context context, Bundle args) throws Exception {
            String label = args.getString("checkpoint", "post-upgrade");
            check(label.equals("pre-upgrade") || label.equals("post-upgrade"), "Invalid private checkpoint name");
            File path = new File(context.getNoBackupFilesDir(), "patcheddit-device-" + label + ".json");
            SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
            if ("capture-state".equals(args.getString("phase"))) {
                check(!path.exists(), "A private checkpoint already exists; refusing to overwrite it");
                JSONObject values = new JSONObject();
                for (var entry : prefs.getAll().entrySet()) {
                    Object value = entry.getValue();
                    String type = value instanceof Boolean ? "boolean" : value instanceof Integer ? "int"
                            : value instanceof Long ? "long" : value instanceof Float ? "float"
                            : value instanceof Set<?> ? "set" : "string";
                    values.put(entry.getKey(), new JSONObject().put("type", type)
                            .put("value", value instanceof Set<?> ? new JSONArray((Set<?>) value) : value));
                }
                JSONObject state = new JSONObject().put("preferences", values).put("accountRows", accountRows(context));
                Files.writeString(path.toPath(), state.toString());
                status("Private " + label + " checkpoint captured; no values exported");
                return;
            }
            check(label.equals("post-upgrade"), "Pre-upgrade checkpoint is read-only");
            JSONObject state = new JSONObject(Files.readString(path.toPath()));
            check(state.getLong("accountRows") == accountRows(context), "Account row count differs from checkpoint");
            JSONObject values = state.getJSONObject("preferences");
            Map<String, Object> expected = new LinkedHashMap<>();
            for (var keys = values.keys(); keys.hasNext();) {
                String key = keys.next();
                JSONObject entry = values.getJSONObject(key);
                Object value = switch (entry.getString("type")) {
                    case "boolean" -> entry.getBoolean("value");
                    case "int" -> entry.getInt("value");
                    case "long" -> entry.getLong("value");
                    case "float" -> (float) entry.getDouble("value");
                    case "set" -> {
                        Set<String> strings = new HashSet<>();
                        JSONArray array = entry.getJSONArray("value");
                        for (int i = 0; i < array.length(); i++) strings.add(array.getString(i));
                        yield strings;
                    }
                    default -> entry.getString("value");
                };
                expected.put(key, value);
            }
            if ("verify-post-state".equals(args.getString("phase"))) {
                check(expected.equals(prefs.getAll()), "Default preferences differ from private baseline; no values exported");
                status("ALL_DEFAULT_PREFERENCES_MATCH_PRIVATE_POST_UPGRADE_BASELINE=true");
                return;
            }
            SharedPreferences.Editor restore = prefs.edit().clear();
            for (var keys = values.keys(); keys.hasNext();) {
                String key = keys.next();
                JSONObject entry = values.getJSONObject(key);
                switch (entry.getString("type")) {
                    case "boolean" -> restore.putBoolean(key, entry.getBoolean("value"));
                    case "int" -> restore.putInt(key, entry.getInt("value"));
                    case "long" -> restore.putLong(key, entry.getLong("value"));
                    case "float" -> restore.putFloat(key, (float) entry.getDouble("value"));
                    case "set" -> {
                        Set<String> strings = new HashSet<>();
                        JSONArray array = entry.getJSONArray("value");
                        for (int i = 0; i < array.length(); i++) strings.add(array.getString(i));
                        restore.putStringSet(key, strings);
                    }
                    default -> restore.putString(key, entry.getString("value"));
                }
            }
            check(restore.commit(), "Could not restore private post-upgrade checkpoint");
            check(expected.equals(prefs.getAll()), "Restored preferences differ from private baseline");
            status("Private post-upgrade preferences restored; account row count unchanged");
    }

    private static void verifyPrivateRealBackupExport(ClassLoader loader, Context context) throws Exception {
        Class<?> storage = loader.loadClass("app.morphe.extension.boost.backup.BoostBackupStorage");
        Method export = declared(storage, "exportBackup", Context.class, java.io.OutputStream.class);
        java.io.PipedInputStream input = new java.io.PipedInputStream(64 * 1024);
        java.io.PipedOutputStream output = new java.io.PipedOutputStream(input);
        FutureTask<Boolean> inspect = new FutureTask<>(() -> {
            Set<String> entries = new HashSet<>();
            byte[] drain = new byte[8192];
            boolean manifest = false;
            try (java.util.zip.ZipInputStream zip = new java.util.zip.ZipInputStream(input)) {
                for (ZipEntry entry; (entry = zip.getNextEntry()) != null;) {
                    entries.add(entry.getName());
                    if (entry.getName().equals("manifest.properties")) {
                        Properties properties = new Properties();
                        properties.load(zip);
                        manifest = context.getPackageName().equals(properties.getProperty("packageName"))
                                && "1".equals(properties.getProperty("formatVersion"));
                    } else {
                        while (zip.read(drain) != -1) Arrays.fill(drain, (byte) 0);
                    }
                    zip.closeEntry();
                }
            } finally {
                Arrays.fill(drain, (byte) 0);
            }
            return manifest && entries.contains("databases/reddit.db")
                    && entries.contains("shared_prefs/" + context.getPackageName() + "_preferences.xml");
        });
        Thread reader = new Thread(inspect, "Patcheddit-private-export-validator");
        reader.start();
        try {
            export.invoke(null, context, output);
            output.close();
            check(inspect.get(30, TimeUnit.SECONDS), "Actual native backup stream has an invalid structure");
            check(!new File(context.getNoBackupFilesDir(), "patcheddit-full-backup/staging").exists(),
                    "Actual read-only export retained credential-bearing staging files");
        } finally {
            output.close(); input.close(); reader.interrupt(); reader.join(5000);
        }
        stage("Actual saved-data backup export validated in-process: ZIP/CRC and public manifest valid. "
                + "Private bytes streamed/drained inside Boost only; no credential archive saved or copied off-device.");
        status("PASS actual native backup export validated privately in-process; no user restore staged");
    }

    private static void verifyPrivateRealTokenExport(ClassLoader loader) throws Exception {
        Class<?> session = loader.loadClass("nd2");
        FutureTask<Void> initialize = new FutureTask<>(() -> { session.getMethod("D").invoke(null); return null; });
        PatchedditInstrumentation.instance.runOnMainSync(initialize);
        initialize.get(10, TimeUnit.SECONDS);
        try {
            Field instance = session.getDeclaredField("r"); instance.setAccessible(true);
            session.getMethod("b").invoke(instance.get(null));
            Class<?> accounts = loader.loadClass(OAUTH + "OAuthTokenAccounts");
            String username = (String) accounts.getMethod("currentUsername").invoke(null);
            check(username != null, "No selected account available for private export validation");
            String clientId = (String) accounts.getMethod("clientId").invoke(null);
            Object payload = accounts.getMethod("export", String.class, String.class).invoke(null, username, clientId);
            String json = (String) payload.getClass().getMethod("toJson").invoke(payload);
            Object parsed = payload.getClass().getMethod("parse", String.class).invoke(null, json);
            check(!((String) parsed.getClass().getField("accessToken").get(parsed)).isEmpty()
                            && !((String) parsed.getClass().getField("refreshToken").get(parsed)).isEmpty(),
                    "Selected account export did not contain both credential fields");
            expectFailure(() -> accounts.getMethod("export", String.class, String.class)
                    .invoke(null, username, "synthetic-wrong-client"), loader.loadClass(OAUTH + "OAuthTokenException"));
            json = null;
        } catch (Throwable failure) {
            while (failure.getCause() != null) failure = failure.getCause();
            throw new AssertionError("Private native token export validation failed: "
                    + failure.getClass().getName() + " (all credential details withheld)");
        }
        stage("Actual selected-account token export and parser validated internally, including wrong-client rejection. "
                + "No token values, account names, or client IDs displayed/logged; token UI never opened.");
        status("PASS actual selected-account export/schema privately; no account imported or activated");
    }

    private static void verifyLock(ClassLoader loader, Scope scope) throws Exception {
        Class<?> lock = loader.loadClass("app.morphe.extension.shared.settings.MatureContentLock");
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(scope);
        check(prefs.edit().putBoolean("pref_nsfw", true)
                .putBoolean("disable_nsfw_forever", false).commit(), "Could not seed isolated lock settings");
        stage("Fixture preference store before activation: unlocked. Real installation remains OFF (USER_SKIPPED).");
        lock.getMethod("enable", Context.class).invoke(null, scope);
        check((Boolean) lock.getMethod("isLocked", Context.class).invoke(null, scope)
                        && !prefs.getBoolean("pref_nsfw", true)
                        && prefs.getBoolean("disable_nsfw_forever", false),
                "Isolated permanent activation did not enforce native settings");
        stage("Production enable(isolated context): locked=true, native pref_nsfw=false; real lock unchanged.");
        lock.getMethod("restoreBoostSetting", Context.class, boolean.class).invoke(null, scope, false);
        check(prefs.getBoolean(LOCK, false), "Restoring unlocked settings removed an isolated active lock");
        Class<?> filter = loader.loadClass("app.morphe.extension.shared.fixes.feed.MatureContentFilter");
        Method apply = declared(filter, "filter", String.class, String.class);
        String input = "{\"kind\":\"Listing\",\"data\":{\"children\":["
                + "{\"kind\":\"t3\",\"data\":{\"id\":\"marked\",\"over_18\":true}},"
                + "{\"kind\":\"t3\",\"data\":{\"id\":\"safe\",\"over_18\":false}}]}}";
        String output = (String) apply.invoke(null, input, "/hot");
        var children = new JSONObject(output).getJSONObject("data").getJSONArray("children");
        check(children.length() == 1 && "safe".equals(children.getJSONObject(0).getJSONObject("data").getString("id")),
                "Isolated synthetic filtering retained marked content");
        stage("Actual production filter output: " + children.toString());
        expectFailure(() -> apply.invoke(null, "{invalid", "/hot"), IOException.class);
        status("PASS isolated NSFW activation, irreversible restore semantics, filtering and malformed input");
    }

    private static void verifyBackup(ClassLoader loader, Scope scope) throws Exception {
        Class<?> storage = loader.loadClass("app.morphe.extension.boost.backup.BoostBackupStorage");
        Method export = declared(storage, "exportBackup", Context.class, java.io.OutputStream.class);
        Method stage = declared(storage, "stageRestore", Context.class, java.io.InputStream.class);
        Method apply = declared(storage, "applyPendingRestore", Context.class);
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(scope);
        check(prefs.edit().putString("fixture_value", "source").putBoolean(LOCK, false).commit(),
                "Could not seed isolated backup settings");
        File database = scope.getDatabasePath("reddit.db");
        try (SQLiteDatabase db = SQLiteDatabase.openOrCreateDatabase(database, null)) {
            db.execSQL("CREATE TABLE User (Name TEXT, refreshToken TEXT)");
            db.execSQL("INSERT INTO User VALUES ('fixture_backup_user','synthetic-backup-token')");
            db.setVersion(1);
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        export.invoke(null, scope, bytes);
        byte[] backup = bytes.toByteArray();
        check(backup.length > 0, "Isolated backup export was empty");
        stage("Exported " + backup.length + " ZIP bytes from fixture-only preferences and synthetic User database.");
        File pending = new File(scope.getNoBackupFilesDir(), "patcheddit-full-backup/pending");
        expectFailure(() -> stage.invoke(null, scope, new ByteArrayInputStream(Arrays.copyOf(backup, 12))),
                IOException.class);
        expectFailure(() -> stage.invoke(null, scope, new ByteArrayInputStream(manifestArchive(
                "com.example.wrong", 1))), IOException.class);
        long version = scope.getPackageManager().getPackageInfo(scope.getPackageName(), 0).getLongVersionCode();
        expectFailure(() -> stage.invoke(null, scope, new ByteArrayInputStream(manifestArchive(
                scope.getPackageName(), version + 1))), IOException.class);
        check(!pending.exists(), "A rejected isolated backup left a pending restore");
        stage("Rejected truncated / wrong-package / future-version ZIPs. No pending restore created.");

        File target = new File(scope.getDataDir(), "shared_prefs/" + scope.getPackageName() + "_preferences.xml");
        check(target.getParentFile().mkdirs() || target.getParentFile().isDirectory(),
                "Could not create isolated destination settings");
        Files.writeString(target.toPath(), "<?xml version=\"1.0\" encoding=\"utf-8\"?><map>"
                + "<boolean name=\"" + LOCK + "\" value=\"true\"/>"
                + "<string name=\"fixture_value\">destination</string></map>");
        try (SQLiteDatabase db = SQLiteDatabase.openDatabase(database.getPath(), null, SQLiteDatabase.OPEN_READWRITE)) {
            db.execSQL("DELETE FROM User");
            db.execSQL("INSERT INTO User VALUES ('fixture_destination_user','synthetic-destination-token')");
        }
        stage.invoke(null, scope, new ByteArrayInputStream(backup));
        check(pending.isDirectory(), "Valid isolated backup was not staged");
        stage("Valid fixture ZIP staged; destination value is still destination until apply.");
        expectFailure(() -> stage.invoke(null, scope, new ByteArrayInputStream(backup)), IOException.class);
        check((Boolean) apply.invoke(null, scope), "Isolated pending restore was not applied");
        String restored = Files.readString(target.toPath());
        check(restored.contains(">source<") && restored.contains("name=\"" + LOCK + "\" value=\"true\""),
                "Isolated restore lost source settings or the destination's permanent lock");
        try (SQLiteDatabase db = SQLiteDatabase.openDatabase(database.getPath(), null, SQLiteDatabase.OPEN_READONLY)) {
            check(DatabaseUtils.longForQuery(db, "SELECT count(*) FROM User WHERE Name=?",
                    new String[]{"fixture_backup_user"}) == 1, "Isolated account database was not restored");
            check(DatabaseUtils.longForQuery(db, "SELECT count(*) FROM User", null) == 1,
                    "Isolated restore merged destination accounts");
        }
        check(!(Boolean) apply.invoke(null, scope), "Completed isolated restore was applied twice");
        stage("Applied fixture restore: value=source, source account restored, destination lock preserved; second apply is a no-op.");
        Arrays.fill(backup, (byte) 0);
        status("PASS isolated backup export/stage/apply, rejection paths, account DB and lock preservation");
    }

    private static byte[] manifestArchive(String app, long version) throws Exception {
        Properties properties = new Properties();
        properties.setProperty("formatVersion", "1");
        properties.setProperty("packageName", app);
        properties.setProperty("versionCode", Long.toString(version));
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(output)) {
            zip.putNextEntry(new ZipEntry("manifest.properties"));
            properties.store(zip, "Synthetic fixture");
            zip.closeEntry();
        }
        return output.toByteArray();
    }

    private static void verifyOAuth(ClassLoader loader) throws Exception {
        Class<?> payload = loader.loadClass(OAUTH + "OAuthTokenPayload");
        Method parse = payload.getMethod("parse", String.class);
        for (String invalid : new String[]{"{}", "{", "{\"access_token\":1,\"refresh_token\":\"fixture\"}"}) {
            expectFailure(() -> parse.invoke(null, invalid), loader.loadClass(OAUTH + "OAuthTokenException"));
        }
        Object input = parse.invoke(null, "{\"access_token\":\"fixture-old-access\","
                + "\"refresh_token\":\"fixture-refresh\",\"username\":\"fixture_user\","
                + "\"client_id\":\"fixture-client\"}");
        stage("Synthetic OAuth JSON parsed. Real token screen/account store never opened or replaced.");
        for (int[] statuses : new int[][]{{200, 200, 200}, {401, 200, 200}}) {
            Object result = validate(loader, input, "fixture-client", statuses,
                    new String[]{ME, REFRESHED, ME}, 3);
            Object tokens = result.getClass().getField("tokens").get(result);
            check("Fixture_User".equals(tokens.getClass().getField("username").get(tokens)),
                    "Synthetic OAuth validation returned a wrong owner");
            check("fixture-fresh-access".equals(tokens.getClass().getField("accessToken").get(tokens)),
                    "Synthetic OAuth refresh did not produce fresh credentials");
            stage("Validated synthetic owner: " + tokens.getClass().getField("username").get(tokens)
                    + "; original access HTTP " + statuses[0] + "; fresh synthetic access produced. No account saved.");
        }
        Class<?> error = loader.loadClass(OAUTH + "OAuthTokenException");
        expectFailure(() -> validate(loader, input, "other-client", new int[]{}, new String[]{}, 0), error);
        expectFailure(() -> validate(loader, input, "fixture-client", new int[]{429}, new String[]{"{}"}, 1), error);
        expectFailure(() -> validate(loader, input, "fixture-client", new int[]{200, 400},
                new String[]{ME, "{}"}, 2), error);
        expectFailure(() -> validate(loader, input, "fixture-client", new int[]{200, 200, 200},
                new String[]{ME, REFRESHED, "{\"name\":\"Different_User\"}"}, 3), error);
        expectFailure(() -> validate(loader, input, "fixture-client", new int[]{200},
                new String[]{"{invalid"}, 1), error);
        stage("Rejected wrong client/owner, revoked refresh, HTTP 429 and malformed JSON without saving an account.");
        status("PASS synthetic OAuth success, expired access, owner/client mismatch, revoked refresh and errors; no account saved");
    }

    private static Object validate(ClassLoader loader, Object input, String clientId, int[] statuses,
                                   String[] bodies, int expectedRequests) throws Exception {
        Class<?> clientType = loader.loadClass("okhttp3.OkHttpClient");
        Class<?> interceptor = loader.loadClass("okhttp3.Interceptor");
        Class<?> chain = loader.loadClass("okhttp3.Interceptor$Chain");
        Class<?> requestType = loader.loadClass("okhttp3.Request");
        int[] count = {0};
        Object transport = Proxy.newProxyInstance(loader, new Class<?>[]{interceptor}, (proxy, method, args) -> {
            if (method.getDeclaringClass() == Object.class) {
                if (method.getName().equals("toString")) return "isolated synthetic OAuth transport";
                if (method.getName().equals("hashCode")) return System.identityHashCode(proxy);
                return proxy == args[0];
            }
            Object request = chain.getMethod("request").invoke(args[0]);
            String url = requestType.getMethod("url").invoke(request).toString();
            int index = count[0]++;
            check(index < statuses.length, "Unexpected synthetic OAuth request");
            check(url.equals(index == 1 ? "https://www.reddit.com/api/v1/access_token"
                    : "https://oauth.reddit.com/api/v1/me"), "Unexpected synthetic OAuth route");
            String auth = (String) requestType.getMethod("header", String.class).invoke(request, "Authorization");
            check(auth != null && (index == 1 ? auth.startsWith("Basic ")
                    : auth.equals("bearer " + (index == 0 ? "fixture-old-access" : "fixture-fresh-access"))),
                    "Synthetic OAuth request used unexpected credentials");
            Class<?> builder = loader.loadClass("okhttp3.Response$Builder");
            Class<?> protocol = loader.loadClass("okhttp3.Protocol");
            Class<?> body = loader.loadClass("okhttp3.ResponseBody");
            Class<?> mime = loader.loadClass("okhttp3.MediaType");
            Object response = builder.getConstructor().newInstance();
            builder.getMethod("request", requestType).invoke(response, request);
            builder.getMethod("protocol", protocol).invoke(response, protocol.getField("HTTP_1_1").get(null));
            builder.getMethod("code", int.class).invoke(response, statuses[index]);
            builder.getMethod("message", String.class).invoke(response, "Synthetic fixture");
            builder.getMethod("body", body).invoke(response,
                    body.getMethod("create", String.class, mime).invoke(null, bodies[index],
                            mime.getMethod("get", String.class).invoke(null, "application/json")));
            return builder.getMethod("build").invoke(response);
        });
        Class<?> builder = loader.loadClass("okhttp3.OkHttpClient$Builder");
        Object configured = builder.getConstructor().newInstance();
        builder.getMethod("addInterceptor", interceptor).invoke(configured, transport);
        builder.getMethod("followRedirects", boolean.class).invoke(configured, false);
        Object client = builder.getMethod("build").invoke(configured);
        Class<?> validator = loader.loadClass(OAUTH + "OAuthTokenValidator");
        var constructor = validator.getDeclaredConstructor(clientType);
        constructor.setAccessible(true);
        Object instance = constructor.newInstance(client);
        try {
            return validator.getMethod("validate", input.getClass(), String.class, String.class)
                    .invoke(instance, input, clientId, "fixture-agent/1");
        } finally {
            check(count[0] == expectedRequests, "Synthetic OAuth validation made an unexpected request count");
        }
    }

    private static void verifyReports(ClassLoader loader, Scope scope) throws Exception {
        Class<?> type = loader.loadClass("app.morphe.extension.shared.debug.ExceptionLogStore");
        Object store = type.getConstructor(File.class).newInstance(new File(scope.getNoBackupFilesDir(), "reports"));
        Method append = type.getMethod("append", Throwable.class, String.class);
        Method reports = type.getMethod("reports");
        append.invoke(store, new IOException("Authorization: Bearer synthetic-redaction-value"), "synthetic fixture");
        append.invoke(store, new IllegalStateException("synthetic-second-report"), "synthetic fixture");
        List<?> entries = (List<?>) reports.invoke(store);
        check(entries.size() == 2, "Isolated report list lost a synthetic entry");
        String read = (String) type.getMethod("read").invoke(store);
        check(!read.contains("synthetic-redaction-value") && read.contains("[redacted]"),
                "Isolated report did not redact synthetic credentials");
        stage("Actual isolated report-store contents:\n" + read);
        Method delete = type.getMethod("deleteReport", entries.get(0).getClass());
        check((Boolean) delete.invoke(store, entries.get(0)), "Could not delete a selected isolated report");
        check(((List<?>) reports.invoke(store)).size() == 1, "Deleting an isolated report removed its sibling");
        stage("Selective delete succeeded: one synthetic report remains; real reports never loaded or cleared.");
        Object stale = ((List<?>) reports.invoke(store)).get(0);
        type.getMethod("clear").invoke(store);
        append.invoke(store, new IOException("replacement synthetic report"), "synthetic fixture");
        check(!(Boolean) delete.invoke(store, stale), "A stale isolated report deleted rewritten content");
        type.getMethod("clear").invoke(store);
        check(((List<?>) reports.invoke(store)).isEmpty(), "Isolated clear left a report");
        stage("Stale preview could not delete rewritten content. Isolated clear leaves zero synthetic reports.");
        File blocked = new File(scope.getNoBackupFilesDir(), "not-a-directory");
        Files.writeString(blocked.toPath(), "fixture");
        Object invalid = type.getConstructor(File.class).newInstance(blocked);
        expectFailure(() -> append.invoke(invalid, new IOException("synthetic"), "fixture"), IOException.class);
        Class<?> hook = loader.loadClass("app.morphe.extension.shared.debug.ExceptionHook");
        Field destination = hook.getDeclaredField("store"); destination.setAccessible(true);
        Object originalStore = destination.get(null);
        SharedPreferences live = PreferenceManager.getDefaultSharedPreferences(scope.getBaseContext());
        String enabled = "morphe_patch_log_exceptions";
        Object previous = live.getAll().get(enabled);
        try {
            destination.set(null, store);
            check(live.edit().putBoolean(enabled, true).commit(), "Could not enable isolated hook");
            Method handle = hook.getMethod("handleException", Throwable.class, String.class);
            handle.invoke(null, new IOException("fixture-hook-enabled"), "owned fixture callback");
            String recorded = (String) type.getMethod("read").invoke(store);
            check(recorded.contains("fixture-hook-enabled"), "Real Android exception hook did not reach isolated store");
            check(live.edit().putBoolean(enabled, false).commit(), "Could not disable isolated hook");
            handle.invoke(null, new IOException("fixture-hook-disabled"), "owned fixture callback");
            check(recorded.equals(type.getMethod("read").invoke(store)), "Disabled exception hook recorded a new event");
        } finally {
            destination.set(null, originalStore);
            SharedPreferences.Editor restore = live.edit();
            if (previous == null) restore.remove(enabled); else restore.putBoolean(enabled, (Boolean) previous);
            check(restore.commit(), "Could not restore exception hook setting");
        }
        stage("Actual Android ExceptionHook: enabled event captured in isolated store; disabled event suppressed. Global diagnostic store restored.");
        status("PASS isolated report append/redaction/selective deletion/stale protection/clear/storage failure and actual Android hook on/off");
    }

    private static void openRecording(Context context, String name) throws Exception {
        check(List.of("22-full-backup", "23-oauth-validation", "25-log-reports", "26-nsfw-filtering").contains(name),
                "Unknown safe data recording");
        recordActivity = PatchedditInstrumentation.instance.startActivitySync(new Intent()
                .setClassName(context, "com.rubenmayayo.reddit.ui.preferences.v2.SettingsActivityCompat")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        FutureTask<Void> setup = new FutureTask<>(() -> {
            android.widget.ScrollView scroll = new android.widget.ScrollView(recordActivity);
            recordRows = new LinearLayout(recordActivity);
            recordRows.setOrientation(LinearLayout.VERTICAL);
            recordRows.setPadding(24, 24, 24, 24);
            recordRows.setBackgroundColor(android.graphics.Color.WHITE);
            scroll.addView(recordRows);
            recordActivity.setContentView(scroll);
            return null;
        });
        PatchedditInstrumentation.instance.runOnMainSync(setup);
        setup.get(10, TimeUnit.SECONDS);
        stage("Public fixture: " + name);
        stage("Normal Boost package; production helpers with isolated synthetic state. No live-account replacement.");
        Thread.sleep(8000);
    }

    private static void stage(String text) throws Exception {
        if (recordRows == null) return;
        FutureTask<Void> show = new FutureTask<>(() -> {
            TextView label = new TextView(recordActivity);
            label.setText(text);
            label.setTextColor(android.graphics.Color.BLACK);
            label.setTextSize(17);
            label.setPadding(0, 0, 0, 18);
            recordRows.addView(label);
            label.post(() -> label.requestRectangleOnScreen(new android.graphics.Rect(0, 0,
                    label.getWidth(), label.getHeight()), true));
            return null;
        });
        PatchedditInstrumentation.instance.runOnMainSync(show);
        show.get(10, TimeUnit.SECONDS);
        Thread.sleep(1500);
    }

    private static void backupMenus(Context context) throws Exception {
        var instrumentation = PatchedditInstrumentation.instance;
        Activity backup = instrumentation.startActivitySync(new Intent()
                .setClassName(context, "com.rubenmayayo.reddit.BackupActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        int[] picked = {0};
        android.app.Instrumentation.ActivityMonitor monitor = new android.app.Instrumentation.ActivityMonitor() {
            @Override public android.app.Instrumentation.ActivityResult onStartActivity(Intent intent) {
                if (!Intent.ACTION_CREATE_DOCUMENT.equals(intent.getAction())
                        && !Intent.ACTION_OPEN_DOCUMENT.equals(intent.getAction())) return null;
                picked[0]++;
                return new android.app.Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null);
            }
        };
        instrumentation.addMonitor(monitor);
        try {
            Thread.sleep(2000);
            FutureTask<Void> controls = new FutureTask<>(() -> {
                View export = backup.getWindow().getDecorView().findViewWithTag("morphe_full_backup_export");
                View restore = backup.getWindow().getDecorView().findViewWithTag("morphe_full_backup_import");
                check(export != null && restore != null, "Native full-backup actions missing");
                check(export.performClick(), "Native export action failed");
                return null;
            });
            instrumentation.runOnMainSync(controls); controls.get(10, TimeUnit.SECONDS);
            Thread.sleep(2000);
            FutureTask<Void> choose = new FutureTask<>(() -> {
                View positive = latestDialogButton(android.R.id.button1);
                check(positive != null && positive.performClick(), "Export privacy warning missing");
                backup.getWindow().getDecorView().findViewWithTag("morphe_full_backup_import").performClick();
                return null;
            });
            instrumentation.runOnMainSync(choose); choose.get(10, TimeUnit.SECONDS);
            instrumentation.waitForIdleSync();
            check(picked[0] == 2, "Native export/import did not reach safely cancelled document intents");
            FutureTask<Void> confirm = new FutureTask<>(() -> {
                context.getClassLoader().loadClass("app.morphe.extension.boost.backup.BoostFullBackup")
                        .getMethod("onDocumentResult", Activity.class, int.class, int.class, Intent.class)
                        .invoke(null, backup, 15002, Activity.RESULT_OK,
                                new Intent().setData(android.net.Uri.parse("content://patcheddit.synthetic/not-opened")));
                return null;
            });
            instrumentation.runOnMainSync(confirm); confirm.get(10, TimeUnit.SECONDS);
            Thread.sleep(2000);
            FutureTask<Void> cancel = new FutureTask<>(() -> {
                View negative = latestDialogButton(android.R.id.button2);
                check(negative != null && negative.performClick(), "Native restore confirmation cannot be cancelled");
                return null;
            });
            instrumentation.runOnMainSync(cancel); cancel.get(10, TimeUnit.SECONDS);
        } finally {
            instrumentation.removeMonitor(monitor);
            instrumentation.runOnMainSync(backup::finish);
        }
        stage("Native Backup UI export/import intents cancelled; real replace-data confirmation cancelled. No real backup exported/staged.");
    }

    private static View latestDialogButton(int id) throws Exception {
        Class<?> manager = Class.forName("android.view.WindowManagerGlobal");
        Object global = manager.getMethod("getInstance").invoke(null);
        Field field = manager.getDeclaredField("mViews");
        field.setAccessible(true);
        List<?> roots = (List<?>) field.get(global);
        for (int i = roots.size() - 1; i >= 0; i--) {
            View button = ((View) roots.get(i)).findViewById(id);
            if (button != null) return button;
        }
        return null;
    }

    private static long accountRows(Context context) {
        File path = context.getDatabasePath("reddit.db");
        if (!path.isFile()) return -1;
        try (SQLiteDatabase database = SQLiteDatabase.openDatabase(path.getPath(), null, SQLiteDatabase.OPEN_READONLY)) {
            return DatabaseUtils.longForQuery(database, "SELECT count(*) FROM User", null);
        }
    }

    private static void display(Context context, boolean locked) throws Exception {
        Activity activity = PatchedditInstrumentation.instance.startActivitySync(new Intent()
                .setClassName(context, "com.rubenmayayo.reddit.ui.preferences.v2.SettingsActivityCompat")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try {
            FutureTask<Void> render = new FutureTask<>(() -> {
                LinearLayout list = new LinearLayout(activity);
                list.setOrientation(LinearLayout.VERTICAL);
                list.setPadding(32, 48, 32, 32);
                for (String label : List.of("Isolated synthetic data tests — normal Boost app",
                        "Existing NSFW lock: " + locked + " (read only; unchanged)",
                        "PASS: synthetic permanent-lock activation and restore",
                        "PASS: synthetic backup export → stage → restore",
                        "PASS: synthetic OAuth validation; no account saved",
                        "PASS: isolated report deletion; real reports untouched",
                        "Live preferences and account row count unchanged",
                        "This is a backend fixture summary, not a live-account restore or token import.")) {
                    TextView text = new TextView(activity);
                    text.setText(label);
                    text.setTextSize(18);
                    text.setPadding(0, 0, 0, 24);
                    list.addView(text);
                }
                activity.setContentView(list);
                return null;
            });
            PatchedditInstrumentation.instance.runOnMainSync(render);
            render.get(10, TimeUnit.SECONDS);
            Thread.sleep(8000);
        } finally {
            PatchedditInstrumentation.instance.runOnMainSync(activity::finish);
        }
    }

    private static Method declared(Class<?> type, String name, Class<?>... parameters) throws Exception {
        Method method = type.getDeclaredMethod(name, parameters);
        method.setAccessible(true);
        return method;
    }

    private interface Operation { void run() throws Exception; }

    private static void expectFailure(Operation operation, Class<?> expected) throws Exception {
        try {
            operation.run();
        } catch (InvocationTargetException error) {
            if (expected.isInstance(error.getCause())) return;
            throw error;
        }
        throw new AssertionError("Expected isolated failure: " + expected.getSimpleName());
    }

    private static void status(String message) {
        Bundle result = new Bundle();
        result.putString("stream", message + "\n");
        PatchedditInstrumentation.instance.sendStatus(0, result);
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private static final class Scope extends ContextWrapper implements AutoCloseable {
        private final File root;
        private final String prefix = "patcheddit_safe_fixture_" + UUID.randomUUID().toString().replace("-", "") + "_";
        private final Set<String> preferences = new HashSet<>();

        Scope(Context context) throws IOException {
            super(context);
            root = new File(context.getNoBackupFilesDir(), prefix);
            check(root.mkdir(), "Could not create a fresh isolated fixture directory");
        }

        @Override public Context getApplicationContext() { return this; }
        @Override public File getDataDir() { return root; }
        @Override public File getNoBackupFilesDir() {
            File directory = new File(root, "no_backup");
            check(directory.mkdirs() || directory.isDirectory(), "Could not create isolated no-backup directory");
            return directory;
        }
        @Override public File getDatabasePath(String name) {
            check(!name.contains("/") && !name.contains("\\"), "Invalid fixture database name");
            File directory = new File(root, "databases");
            check(directory.mkdirs() || directory.isDirectory(), "Could not create isolated database directory");
            return new File(directory, name);
        }
        @Override public SharedPreferences getSharedPreferences(String name, int mode) {
            String isolated = prefix + name;
            preferences.add(isolated);
            return getBaseContext().getSharedPreferences(isolated, mode);
        }
        @Override public void close() throws Exception {
            for (String name : preferences) {
                check(name.startsWith(prefix), "Refusing to delete nonfixture preferences");
                check(getBaseContext().deleteSharedPreferences(name), "Could not remove isolated preferences");
            }
            try (var files = Files.walk(root.toPath())) {
                for (var file : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(file);
            }
        }
    }
}

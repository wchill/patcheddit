/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */
package app.patcheddit.fixture;

import android.app.Activity;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

import org.json.JSONObject;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

/** Real APK deserializer/model/holder/layout contracts, not lookalike fixture DTOs. */
final class BoostNativeModelViews {
    static Object parse(BoostNativeUiSupport scope, JSONObject data, boolean comment) throws Exception {
        Class<?> retry = scope.loader.loadClass("app.morphe.extension.boost.http.reddit.ArcticShiftRetry");
        Method parse = retry.getDeclaredMethod("parseItem", String.class, boolean.class);
        parse.setAccessible(true);
        return parse.invoke(null, data.toString(), comment);
    }

    static Bound bind(BoostNativeUiSupport scope, Activity activity, ViewGroup parent, Object model,
                      boolean comment, boolean preview) throws Exception {
        String layout = comment ? "row_comment_content"
                : preview ? "row_submission_default_cardview" : "row_submission_comments";
        View root = activity.getLayoutInflater().inflate(activity.getResources()
                .getIdentifier(layout, "layout", activity.getPackageName()), parent, false);
        parent.addView(root);
        Class<?> holderType = scope.loader.loadClass("com.rubenmayayo.reddit.ui.adapters."
                + (comment ? "CommentViewHolder" : "SubmissionViewHolder"));
        Class<?> listener = scope.loader.loadClass(comment ? "bv" : "t13");
        Object callback = Proxy.newProxyInstance(scope.loader, new Class<?>[]{listener}, (proxy, method, values) -> {
            if (method.getReturnType() == boolean.class) return false;
            if (method.getReturnType() == int.class) return 0;
            return null;
        });
        Object holder = comment ? holderType.getConstructor(View.class, listener, boolean.class)
                .newInstance(root, callback, false)
                : holderType.getConstructor(View.class, listener, scope.loader.loadClass("eh1"))
                        .newInstance(root, callback, scope.loader.loadClass("eh1").getEnumConstants()[0]);
        Object glide = scope.loader.loadClass("com.bumptech.glide.a").getMethod("d", Context.class)
                .invoke(null, activity);
        if (preview) BoostNativeUiSupport.field(holderType, "E0").setBoolean(holder, true);
        Method bind = holderType.getMethod("w", model.getClass(), boolean.class, boolean.class,
                boolean.class, scope.loader.loadClass("f41"));
        bind.invoke(holder, model, false, !preview && !comment, true, glide);
        root.setTag(holder);
        return new Bound(root, holder, model, bind, glide, comment, preview);
    }

    static final class Bound {
        final View root;
        final Object holder, model, glide;
        final Method method;
        final boolean comment, preview;
        Bound(View root, Object holder, Object model, Method method, Object glide, boolean comment, boolean preview) {
            this.root = root; this.holder = holder; this.model = model; this.method = method;
            this.glide = glide; this.comment = comment; this.preview = preview;
        }
        void rebind() throws Exception { method.invoke(holder, model, false, !preview && !comment, true, glide); }
    }
}

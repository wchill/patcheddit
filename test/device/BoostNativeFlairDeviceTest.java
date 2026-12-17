/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */
package app.patcheddit.fixture;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.os.Bundle;
import android.util.AttributeSet;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Attached native RichFlairView color binding, including recycled widget reset and native off state. */
public final class BoostNativeFlairDeviceTest {
    public static void run(Context context, Bundle args) throws Exception {
        try (BoostNativeUiSupport scope = new BoostNativeUiSupport(context, args, "29-native-flair")) {
            Activity host = scope.publicHost("Actual native flair widgets");
            Class<?> modelType = scope.loader.loadClass("com.rubenmayayo.reddit.models.reddit.FlairModel");
            Class<?> viewType = scope.loader.loadClass("com.rubenmayayo.reddit.models.reddit.RichFlairView");
            scope.recordingReady();
            for (boolean night : new boolean[]{false, true}) {
                scope.preferences.edit().putBoolean("morphe_patch_readable_boost_flair_labels", true).commit();
                BoostNativeUiSupport.onMain(() -> {
                    var theme = host.getResources().newTheme(); theme.setTo(host.getTheme());
                    theme.applyStyle(night ? android.R.style.Theme_Material : android.R.style.Theme_Material_Light, true);
                    ContextThemeWrapper themed = new ContextThemeWrapper(host, theme);
                    LinearLayout root = new LinearLayout(themed); root.setOrientation(LinearLayout.VERTICAL);
                    root.setPadding(24, 90, 24, 24); root.setBackgroundColor(night ? Color.BLACK : Color.WHITE);
                    TextView heading = new TextView(themed); heading.setText("Actual native RichFlairView · " + (night ? "dark" : "light"));
                    heading.setTextColor(night ? Color.WHITE : Color.BLACK); root.addView(heading);
                    for (String background : new String[]{"#ffffff", "#000000", "#fefefe", "#010101", "transparent", "invalid-color"}) {
                        boolean light = background.equals("#ffffff") || background.equals("#fefefe");
                        Object model = modelType.getConstructor().newInstance();
                        BoostNativeUiSupport.field(modelType, "b").set(model, "Native flair · " + background);
                        BoostNativeUiSupport.field(modelType, "y").set(model, background);
                        BoostNativeUiSupport.field(modelType, "c").set(model, light ? "light" : "dark");
                        LinearLayout flair = (LinearLayout) viewType.getConstructor(Context.class, AttributeSet.class).newInstance(themed, null);
                        root.addView(flair, new LinearLayout.LayoutParams(-2, -2));
                        viewType.getMethod("setRichFlair", modelType).invoke(flair, model);
                        TextView text = childText(flair);
                        BoostNativeUiSupport.check(text != null, "Actual native flair did not create its label");
                        if (!background.equals("transparent") && !background.equals("invalid-color")) BoostNativeUiSupport.check(
                                text.getCurrentTextColor() == (light ? Color.BLACK : Color.WHITE),
                                "Actual attached native flair did not correct unreadable text");
                        // Reuse the same native widget for a readable inverse foreground/background.
                        BoostNativeUiSupport.field(modelType, "c").set(model, light ? "dark" : "light");
                        viewType.getMethod("setRichFlair", modelType).invoke(flair, model);
                        if (!background.equals("transparent") && !background.equals("invalid-color")) BoostNativeUiSupport.check(
                                childText(flair).getCurrentTextColor() == (light ? Color.BLACK : Color.WHITE),
                                "Recycled native flair changed an already readable label");
                    }
                    Object invalid = modelType.getConstructor().newInstance();
                    LinearLayout empty = (LinearLayout) viewType.getConstructor(Context.class, AttributeSet.class).newInstance(themed, null);
                    viewType.getMethod("setRichFlair", modelType).invoke(empty, invalid);
                    BoostNativeUiSupport.check(empty.getVisibility() == View.GONE, "Empty native flair remained visible");
                    host.setContentView(root);
                    return null;
                });
                scope.event("actual-native-flair-attached-white-black-near-transparent-reuse-empty night=" + night);
                if (scope.record) Thread.sleep(2500);
            }
            scope.preferences.edit().putBoolean("morphe_patch_readable_boost_flair_labels", false).commit();
            BoostNativeUiSupport.onMain(() -> {
                Object model = modelType.getConstructor().newInstance();
                BoostNativeUiSupport.field(modelType, "b").set(model, "Native disabled flair");
                BoostNativeUiSupport.field(modelType, "y").set(model, "#ffffff");
                BoostNativeUiSupport.field(modelType, "c").set(model, "light");
                LinearLayout flair = (LinearLayout) viewType.getConstructor(Context.class, AttributeSet.class).newInstance(host, null);
                viewType.getMethod("setRichFlair", modelType).invoke(flair, model);
                BoostNativeUiSupport.check(childText(flair).getCurrentTextColor() == Color.WHITE,
                        "Disabled patch did not preserve native foreground choice");
                return null;
            });
            scope.event("actual-disabled-native-flair-preserves-original-unreadable-color");
        }
    }

    private static TextView childText(LinearLayout flair) {
        for (int i = 0; i < flair.getChildCount(); i++) if (flair.getChildAt(i) instanceof TextView)
            return (TextView) flair.getChildAt(i);
        return null;
    }
}

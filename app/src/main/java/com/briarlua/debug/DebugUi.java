package com.briarlua.debug;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.View;
import android.widget.EditText;

import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.shape.MaterialShapeDrawable;

final class DebugUi {

    private DebugUi() {
    }

    static int dp(View v, int value) {
        return dp(v.getContext(), value);
    }

    static int dp(Context c, int value) {
        return Math.round(value * c.getResources().getDisplayMetrics().density);
    }

    
    static int themeColor(View anchor, int attr, int def) {
        return themeColor(anchor.getContext(), attr, 0, def);
    }

    
    static int themeColor(View anchor, int attr, int fallbackAttr, int def) {
        return themeColor(anchor.getContext(), attr, fallbackAttr, def);
    }

    
    static int themeColor(Context ui, int attr, int def) {
        return themeColor(ui, attr, 0, def);
    }

    static int themeColor(Context ui, int attr, int fallbackAttr, int def) {
        try {
            TypedValue tv = new TypedValue();
            if (ui.getTheme().resolveAttribute(attr, tv, true)) {
                int c = colorOf(ui, tv);
                if (c != Integer.MIN_VALUE) return c;
            }
            if (fallbackAttr != 0 && ui.getTheme().resolveAttribute(fallbackAttr, tv, true)) {
                int c = colorOf(ui, tv);
                if (c != Integer.MIN_VALUE) return c;
            }
        } catch (Throwable ignored) {
            
        }
        return def;
    }

    private static int colorOf(Context c, TypedValue tv) {
        if (tv.type >= TypedValue.TYPE_FIRST_COLOR_INT
                && tv.type <= TypedValue.TYPE_LAST_COLOR_INT) {
            return tv.data;
        }
        if (tv.resourceId != 0) {
            return ContextCompat.getColorStateList(c, tv.resourceId).getDefaultColor();
        }
        return Integer.MIN_VALUE;
    }

    
    static EditText makeSearch(Context ui, String hint) {
        EditText e = new EditText(ui);
        e.setSingleLine(true);
        e.setTextSize(14f);
        e.setHint(hint);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(themeColor(ui,
                com.google.android.material.R.attr.colorSurfaceContainerHighest,
                0x14000000));
        bg.setCornerRadius(1000);
        e.setBackground(bg);
        e.setPadding(dp(ui, 14), dp(ui, 8), dp(ui, 14), dp(ui, 8));
        return e;
    }

    
    static MaterialButton textButton(Context ui, String text) {
        MaterialButton b = new MaterialButton(ui, null,
                androidx.appcompat.R.attr.borderlessButtonStyle);
        b.setText(text);
        b.setTextSize(13f);
        return b;
    }

    
    static MaterialShapeDrawable sheetBackground(Context ui) {
        MaterialShapeDrawable d = new MaterialShapeDrawable();
        int corner = dp(ui, 28);
        d.setShapeAppearanceModel(d.getShapeAppearanceModel().toBuilder()
                .setTopLeftCornerSize(corner)
                .setTopRightCornerSize(corner)
                .build());
        int color = themeColor(ui,
                com.google.android.material.R.attr.colorSurfaceContainerLow,
                com.google.android.material.R.attr.colorSurface, 0xFF353535);
        d.setFillColor(ColorStateList.valueOf(color));
        return d;
    }
}

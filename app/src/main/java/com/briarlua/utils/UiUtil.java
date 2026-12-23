package com.briarlua.utils;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.os.Build;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;

import androidx.annotation.Keep;
import androidx.core.graphics.Insets;
import androidx.core.view.OnApplyWindowInsetsListener;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;

@Keep
public final class UiUtil {

    private static Method sFitsSystemWindowsMethod;
    private static boolean sFitsMethodResolved;

    private UiUtil() {}

    public static boolean isNightMode(Activity activity) {
        int currentNightMode = activity.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK;
        return currentNightMode == Configuration.UI_MODE_NIGHT_YES;
    }

    public static int getStatusBarHeight(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
            int resourceId = context.getResources()
                    .getIdentifier("status_bar_height", "dimen", "android");
            if (resourceId > 0) {
                return context.getResources().getDimensionPixelSize(resourceId);
            }
        }
        return 0;
    }

    public static int getActionBarSize(Context context) {
        TypedValue typedValue = new TypedValue();
        if (context.getTheme().resolveAttribute(android.R.attr.actionBarSize, typedValue, true)) {
            return TypedValue.complexToDimensionPixelSize(
                    typedValue.data,
                    context.getResources().getDisplayMetrics());
        }
        return 0;
    }

    public static void applySystemBarInsets(final View view) {
        applyInsets(view, true, true, true);
    }

    public static void applySystemBarInsets(final Activity activity) {
        applyInsets(activity, true, true, true);
    }

    public static void applyNavigationBarInsets(final View view) {
        applyInsets(view, false, true, false);
    }

    public static void applyNavigationBarInsets(final Activity activity) {
        applyInsets(activity, false, true, false);
    }

    public static void applyStatusBarInsets(final View view) {
        applyInsets(view, true, false, false);
    }

    public static void applyStatusBarInsets(final Activity activity) {
        applyInsets(activity, true, false, false);
    }

    public static void applySystemBarInsets(final Activity activity, final boolean top, final boolean bottom) {
        applyInsets(activity, top, bottom, false);
    }

    public static void applySystemBarInsets(final View view, final boolean top, final boolean bottom) {
        applyInsets(view, top, bottom, false);
    }

    private static void applyInsets(final Activity activity, final boolean top, final boolean bottom, final boolean smartTop) {
        if (activity == null) {
            return;
        }
        WindowCompat.setDecorFitsSystemWindows(activity.getWindow(), false);
        applyInsets(activity.findViewById(android.R.id.content), top, bottom, smartTop);
    }

    private static void applyInsets(final View view, final boolean top, final boolean bottom, final boolean smartTop) {
        if (view == null) {
            return;
        }
        ViewCompat.setOnApplyWindowInsetsListener(view, new OnApplyWindowInsetsListener() {
            @Override
            public WindowInsetsCompat onApplyWindowInsets(View v, WindowInsetsCompat insets) {
                Insets bars = insets.getInsets(
                        WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
                int topInset = top ? bars.top : 0;
                if (topInset > 0 && smartTop && hasInsetAwareChild(v)) {
                    topInset = 0;
                }
                v.setPadding(bars.left, topInset, bars.right, bottom ? bars.bottom : 0);
                return insets;
            }
        });
        if (view.isAttachedToWindow()) {
            view.requestApplyInsets();
        }
    }

    private static boolean hasInsetAwareChild(View view) {
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View child = group.getChildAt(i);
                if (fitsSystemWindows(child) || hasInsetAwareChild(child)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean fitsSystemWindows(View view) {
        if (!sFitsMethodResolved) {
            sFitsMethodResolved = true;
            try {
                sFitsSystemWindowsMethod = View.class.getMethod("getFitsSystemWindows");
            } catch (Throwable e) {
                try {
                    sFitsSystemWindowsMethod = View.class.getMethod("fitsSystemWindows");
                } catch (Throwable e2) {
                    sFitsSystemWindowsMethod = null;
                }
            }
        }
        if (sFitsSystemWindowsMethod == null) {
            return false;
        }
        try {
            Object value = sFitsSystemWindowsMethod.invoke(view);
            return Boolean.TRUE.equals(value);
        } catch (Throwable e) {
            return false;
        }
    }

    public static void keepAboveKeyboard(final View target, final View other) {
        if (target == null) {
            return;
        }
        final WeakReference<View> targetRef = new WeakReference<>(target);
        final WeakReference<View> otherRef = (other == null || other == target)
                ? null : new WeakReference<>(other);
        final Rect frame = new Rect();
        final int[] lastBottom = {Integer.MIN_VALUE};

        target.getViewTreeObserver().addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
            @Override
            public void onGlobalLayout() {
                View t = targetRef.get();
                if (t == null || !t.isAttachedToWindow()) {
                    return;
                }
                View root = t.getRootView();
                if (root == null) {
                    return;
                }
                try {
                    root.getWindowVisibleDisplayFrame(frame);
                } catch (Throwable e) {
                    return;
                }
                int rootH = root.getHeight();
                if (rootH <= 0) {
                    return;
                }
                int bottom = rootH - frame.bottom;
                if (bottom < 0) {
                    bottom = 0;
                }
                if (bottom == lastBottom[0]) {
                    return;
                }
                lastBottom[0] = bottom;
                t.setPadding(t.getPaddingLeft(), t.getPaddingTop(), t.getPaddingRight(), bottom);
                View v = otherRef == null ? null : otherRef.get();
                if (v != null && v.isAttachedToWindow()) {
                    v.setPadding(v.getPaddingLeft(), v.getPaddingTop(), v.getPaddingRight(), bottom);
                }
            }
        });
    }
}
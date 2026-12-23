package com.briarlua.debug;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.material.card.MaterialCardView;

public final class DebugFloat extends MaterialCardView {

    public interface Callbacks {
        void onOpenLog();

        void onExportLog();

        void onHide();

        
        void onPreviewErrorPage();
    }

    private static final String PREFS = "briarlua_debug";
    private static final String KEY_X = "float_x";
    private static final String KEY_Y = "float_y";
    
    static final int REFRESH_INTERVAL_MS = 150;

    private final DebugLog mLog;
    private final Callbacks mCallbacks;
    private final TextView mBadge;
    private final Handler mHandler;
    private final Runnable mRefresh;
    private final DebugLog.Listener mListener;
    private float mSlop;
    private float mDownX, mDownY, mStartX, mStartY;
    private boolean mDragging, mPending, mRestored, mLongPressed;
    
    private int mMarginLeft, mMarginTop;
    private final OnLayoutChangeListener mContentLayout = new OnLayoutChangeListener() {
        @Override
        public void onLayoutChange(View v, int left, int top, int right, int bottom,
                int oldLeft, int oldTop, int oldRight, int oldBottom) {
            if (right - left <= 0 || bottom - top <= 0) return;
            v.removeOnLayoutChangeListener(this);
            applyRestoredPosition((ViewGroup) v);
            clampAndShow();
        }
    };
    
    private final Runnable mLongPress = new Runnable() {
        @Override
        public void run() {
            mLongPressed = true;
            performLongClick();
        }
    };

    private DebugFloat(Activity activity, DebugLog log, Callbacks callbacks) {
        super(activity);
        mLog = log;
        mCallbacks = callbacks;
        mHandler = new Handler(Looper.getMainLooper());
        mRefresh = this::refresh;

        setCardElevation(dp(6));
        setRadius(dp(22));
        
        setStrokeWidth(0);
        setClickable(true);
        setFocusable(true);
        setContentDescription("调试日志");

        mBadge = new TextView(activity);
        mBadge.setTextColor(0xFFFFFFFF);
        mBadge.setTypeface(Typeface.DEFAULT_BOLD);
        mBadge.setTextSize(13f);
        mBadge.setPadding(dp(14), dp(8), dp(14), dp(8));
        mBadge.setMaxLines(1);
        mBadge.setEllipsize(TextUtils.TruncateAt.END);
        addView(mBadge, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        mSlop = 8 * getResources().getDisplayMetrics().density;
        setOnTouchListener(new OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                return handleTouch(v, event);
            }
        });
        setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                mCallbacks.onOpenLog();
            }
        });
        setOnLongClickListener(new OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                showMenu();
                return true;
            }
        });

        
        
        addOnLayoutChangeListener(this::onSelfLayout);

        mListener = new DebugLog.Listener() {
            @Override
            public void onLogChanged(DebugLog log, int added) {
                if (Looper.myLooper() != Looper.getMainLooper()) {
                    mHandler.post(DebugFloat.this::scheduleRefresh);
                } else {
                    scheduleRefresh();
                }
            }
        };
    }

    
    public static DebugFloat attach(Activity activity, DebugLog log, Callbacks callbacks) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return null;
        ViewGroup content = activity.findViewById(android.R.id.content);
        if (content == null || !(content instanceof FrameLayout)) return null;
        DebugFloat f = new DebugFloat(activity, log, callbacks);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.TOP | Gravity.LEFT;
        lp.leftMargin = f.dp(16);
        lp.topMargin = f.dp(96);
        f.mMarginLeft = lp.leftMargin;
        f.mMarginTop = lp.topMargin;
        
        log.addListener(f.mListener);
        f.refresh();
        f.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        
        if (content.getWidth() > 0 && content.getHeight() > 0) {
            f.applyRestoredPosition(content);
        } else {
            
            f.mRestored = false;
            f.setAlpha(0f);
            content.addOnLayoutChangeListener(f.mContentLayout);
        }
        content.addView(f, lp);
        
        f.post(f::clampAndShow);
        return f;
    }

    
    public void detach() {
        mLog.removeListener(mListener);
        mHandler.removeCallbacks(mRefresh);
        mHandler.removeCallbacks(mLongPress);
        if (getParent() instanceof ViewGroup) {
            try {
                ((ViewGroup) getParent()).removeView(this);
            } catch (Throwable ignored) {
            }
        }
    }

    private void onSelfLayout(View v, int left, int top, int right, int bottom,
            int oldLeft, int oldTop, int oldRight, int oldBottom) {
        clampTranslation();
    }

    private void scheduleRefresh() {
        if (mPending) return;
        mPending = true;
        mHandler.postDelayed(mRefresh, REFRESH_INTERVAL_MS);
    }

    private void refresh() {
        mPending = false;
        if (mBadge == null) return;
        long errors = mLog.getCount(DebugLog.LEVEL_ERROR);
        long warns = mLog.getCount(DebugLog.LEVEL_WARN);
        String text = "日志 " + mLog.size();
        if (warns > 0) text += "  警告 " + warns;
        if (errors > 0) text += "  错误 " + errors;
        mBadge.setText(text);
        
        int bg = DebugUi.themeColor(this,
                errors > 0 ? com.google.android.material.R.attr.colorErrorContainer
                           : com.google.android.material.R.attr.colorSurfaceContainerHigh,
                errors > 0 ? 0xFFAA3437 : 0xFF3D374E);
        int fg = DebugUi.themeColor(this,
                errors > 0 ? com.google.android.material.R.attr.colorOnErrorContainer
                           : com.google.android.material.R.attr.colorOnSurface,
                errors > 0 ? 0xFFFFFFFF : 0xFFFFFFFF);
        setCardBackgroundColor(bg);
        mBadge.setTextColor(fg);
        
        clampTranslation();
        
        if (getAlpha() == 0f && getWidth() > 0) setAlpha(1f);
    }

    private boolean handleTouch(View v, MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mDownX = event.getRawX();
                mDownY = event.getRawY();
                mStartX = v.getTranslationX();
                mStartY = v.getTranslationY();
                mDragging = false;
                mLongPressed = false;
                mHandler.postDelayed(mLongPress, android.view.ViewConfiguration.getLongPressTimeout());
                
                return true;
            case MotionEvent.ACTION_MOVE:
                float dx = event.getRawX() - mDownX;
                float dy = event.getRawY() - mDownY;
                if (!mDragging && (Math.abs(dx) > mSlop || Math.abs(dy) > mSlop)) {
                    mDragging = true;
                    mHandler.removeCallbacks(mLongPress);
                    if (getParent() instanceof ViewGroup) {
                        ((ViewGroup) getParent()).requestDisallowInterceptTouchEvent(true);
                    }
                }
                if (mDragging) {
                    v.setTranslationX(mStartX + dx);
                    v.setTranslationY(mStartY + dy);
                    clampTranslation();
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                mHandler.removeCallbacks(mLongPress);
                if (mLongPressed) {
                    mLongPressed = false;
                    return true;
                }
                if (mDragging) {
                    mDragging = false;
                    savePosition();
                    return true;
                }
                
                if (event.getActionMasked() == MotionEvent.ACTION_UP) performClick();
                return true;
            default:
                return false;
        }
    }

    
    private void clampTranslation() {
        View parent = getParent() instanceof View ? (View) getParent() : null;
        if (parent == null || getWidth() == 0 || getHeight() == 0) return;
        float minX = -getLeft();
        float minY = -getTop();
        float maxX = parent.getWidth() - getLeft() - getWidth();
        float maxY = parent.getHeight() - getTop() - getHeight();
        
        androidx.core.view.WindowInsetsCompat wi =
                androidx.core.view.ViewCompat.getRootWindowInsets(this);
        if (wi != null) {
            float top = wi.getSystemWindowInsetTop();
            float bottom = wi.getSystemWindowInsetBottom();
            float left = wi.getSystemWindowInsetLeft();
            float right = wi.getSystemWindowInsetRight();
            minX = Math.max(minX, -getLeft() + left);
            minY = Math.max(minY, -getTop() + top);
            maxX = Math.min(maxX, parent.getWidth() - getLeft() - getWidth() - right);
            maxY = Math.min(maxY, parent.getHeight() - getTop() - getHeight() - bottom);
        }
        if (maxX < minX) maxX = minX;
        if (maxY < minY) maxY = minY;
        float x = Math.max(minX, Math.min(maxX, getTranslationX()));
        float y = Math.max(minY, Math.min(maxY, getTranslationY()));
        if (x != getTranslationX()) setTranslationX(x);
        if (y != getTranslationY()) setTranslationY(y);
    }

    private SharedPreferences prefs() {
        return getContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

        private void savePosition() {
        View parent = getParent() instanceof View ? (View) getParent() : null;
        if (parent == null || getWidth() == 0 || parent.getWidth() == 0) return;
        float cx = getLeft() + getTranslationX() + getWidth() / 2f;
        float cy = getTop() + getTranslationY() + getHeight() / 2f;
        prefs().edit()
                .putFloat(KEY_X, Math.max(0, Math.min(1, cx / parent.getWidth())))
                .putFloat(KEY_Y, Math.max(0, Math.min(1, cy / parent.getHeight())))
                .apply();
    }

        private void applyRestoredPosition(View parent) {
        if (mRestored) return;
        mRestored = true;
        SharedPreferences p = prefs();
        if (!p.contains(KEY_X) && !p.contains(KEY_Y)) return;
        float fx = p.getFloat(KEY_X, -1);
        float fy = p.getFloat(KEY_Y, -1);
        if (fx < 0 || fy < 0) return;
        int w = getMeasuredWidth() > 0 ? getMeasuredWidth() : getWidth();
        int h = getMeasuredHeight() > 0 ? getMeasuredHeight() : getHeight();
        if (w <= 0 || h <= 0) return;
        
        
        setTranslationX(fx * parent.getWidth() - mMarginLeft - w / 2f);
        setTranslationY(fy * parent.getHeight() - mMarginTop - h / 2f);
        clampTranslation();
    }

    
    private void clampAndShow() {
        clampTranslation();
        setAlpha(1f);
    }

    private void showMenu() {
        try {
            androidx.appcompat.widget.PopupMenu menu =
                    new androidx.appcompat.widget.PopupMenu(getContext(), this);
            menu.getMenu().add("导出日志");
            menu.getMenu().add("清空日志");
            menu.getMenu().add("预览崩溃报告页");
            menu.getMenu().add("在本页隐藏调试按钮");
            menu.setOnMenuItemClickListener(
                    new androidx.appcompat.widget.PopupMenu.OnMenuItemClickListener() {
                        @Override
                        public boolean onMenuItemClick(android.view.MenuItem item) {
                            String t = String.valueOf(item.getTitle());
                            if ("导出日志".equals(t)) {
                                mCallbacks.onExportLog();
                            } else if ("清空日志".equals(t)) {
                                mLog.clear();
                            } else if ("预览崩溃报告页".equals(t)) {
                                mCallbacks.onPreviewErrorPage();
                            } else {
                                mCallbacks.onHide();
                            }
                            return true;
                        }
                    });
            menu.show();
        } catch (Throwable e) {
            Toast.makeText(getContext(), "调试菜单打开失败: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}

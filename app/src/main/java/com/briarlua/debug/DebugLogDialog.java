package com.briarlua.debug;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.tabs.TabLayout;

import java.util.ArrayList;
import java.util.List;

public final class DebugLogDialog extends BottomSheetDialog {

    public interface Callbacks {
        
        void onExport();
    }

    private static final int ID_ALL = 1;
    private static final int ID_PRINT = 2;
    private static final int ID_WARN = 3;
    private static final int ID_ERROR = 4;
    
    private static final float SHEET_HEIGHT = 0.8f;
    private static final int TAB_LOG = 0;
    private static final int TAB_VARIABLES = 1;

    private final DebugLog mLog;
    private final Callbacks mCallbacks;
    private final LogAdapter mAdapter;
    
    private final Context mUi;
    private final RecyclerView mList;
    private final TextView mTitle;
    private final TextView mNewCount;
    private final EditText mSearch;
    private final MaterialButtonToggleGroup mFilter;
    private final LinearLayout mLogPage;
    private final DebugVariablesPage mVariables;
    private final DebugLog.Listener mListener;
    private final android.os.Handler mMain = new android.os.Handler(Looper.getMainLooper());
    private int mLevel = -1;
    private boolean mAtBottom = true;
    private int mUnseen;
    private long mLastId;
    private long mClearSeen;
    private long mFirstId;
    
    static final int FLUSH_INTERVAL_MS = 80;
    private volatile boolean mPending;
    private final Runnable mFlush = this::flush;

    public DebugLogDialog(Activity activity, DebugLog log, LuaInspector inspector,
            Callbacks callbacks) {
        
        
        super(activity, com.google.android.material.R.style.Theme_Material3_DayNight_BottomSheetDialog);
        mLog = log;
        mCallbacks = callbacks;
        mAdapter = new LogAdapter();
        mUi = activity;
        
        
        final Context ui = activity;

        int pad = dp(12);
        LinearLayout root = new LinearLayout(ui);
        root.setOrientation(LinearLayout.VERTICAL);

        
        View handle = new View(ui);
        GradientDrawable handleBg = new GradientDrawable();
        int handleColor = DebugUi.themeColor(handle,
                com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFF999999);
        handleBg.setColor((handleColor & 0x00FFFFFF) | 0x66000000);
        handleBg.setCornerRadius(dp(2));
        handle.setBackground(handleBg);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(dp(32), dp(4));
        hlp.gravity = Gravity.CENTER_HORIZONTAL;
        hlp.topMargin = dp(8);
        hlp.bottomMargin = dp(8);
        root.addView(handle, hlp);

        TabLayout tabs = new TabLayout(ui);
        
        tabs.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        tabs.addTab(tabs.newTab().setText("日志"));
        tabs.addTab(tabs.newTab().setText("变量"));
        tabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                boolean vars = tab.getPosition() == TAB_VARIABLES;
                mLogPage.setVisibility(vars ? View.GONE : View.VISIBLE);
                mVariables.setVisibility(vars ? View.VISIBLE : View.GONE);
                if (vars) mVariables.refresh();
            }

            @Override
            public void onTabUnselected(TabLayout.Tab tab) {
            }

            @Override
            public void onTabReselected(TabLayout.Tab tab) {
            }
        });
        root.addView(tabs, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout body = new FrameLayout(ui);
        root.addView(body, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        mLogPage = new LinearLayout(ui);
        mLogPage.setOrientation(LinearLayout.VERTICAL);
        mLogPage.setPadding(pad, dp(4), pad, dp(4));
        body.addView(mLogPage, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        mTitle = new TextView(ui);
        mTitle.setTextSize(11f);
        mTitle.setPadding(0, 0, 0, dp(6));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = dp(8);
        mLogPage.addView(mTitle, tlp);

        mFilter = new MaterialButtonToggleGroup(ui);
        mFilter.setSingleSelection(true);
        mFilter.setSelectionRequired(true);
        addButton(ID_ALL, "全部");
        addButton(ID_PRINT, "输出");
        addButton(ID_WARN, "警告");
        addButton(ID_ERROR, "错误");
        mFilter.check(ID_ALL);
        mFilter.addOnButtonCheckedListener(
                (group, checkedId, isChecked) -> {
                    if (!isChecked) return;
                    if (checkedId == ID_PRINT) {
                        mLevel = DebugLog.LEVEL_PRINT;
                    } else if (checkedId == ID_WARN) {
                        mLevel = DebugLog.LEVEL_WARN;
                    } else if (checkedId == ID_ERROR) {
                        mLevel = DebugLog.LEVEL_ERROR;
                    } else {
                        mLevel = -1;
                    }
                    reload();
                });
        
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        flp.bottomMargin = dp(6);
        mFilter.setGravity(Gravity.CENTER_HORIZONTAL);
        mLogPage.addView(mFilter, flp);

        mSearch = DebugUi.makeSearch(ui, "搜索来源或正文");
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.bottomMargin = dp(4);
        mLogPage.addView(mSearch, slp);
        mSearch.addTextChangedListener(
                new TextWatcher() {
                    @Override
                    public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                    }

                    @Override
                    public void onTextChanged(CharSequence s, int start, int before, int count) {
                    }

                    @Override
                    public void afterTextChanged(Editable s) {
                        reload();
                    }
                });

        FrameLayout listBody = new FrameLayout(ui);
        mList = new RecyclerView(ui);
        mList.setLayoutManager(new LinearLayoutManager(activity));
        mList.setAdapter(mAdapter);
        mList.setHasFixedSize(true);
        listBody.addView(mList, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        mList.addOnScrollListener(
                new RecyclerView.OnScrollListener() {
                    @Override
                    public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                        LinearLayoutManager lm = (LinearLayoutManager) rv.getLayoutManager();
                        if (lm == null) return;
                        int last = lm.findLastVisibleItemPosition();
                        boolean atBottom = last >= lm.getItemCount() - 2;
                        if (atBottom && mAtBottom != atBottom) {
                            mUnseen = 0;
                            updateNewCount();
                        }
                        mAtBottom = atBottom;
                    }
                });

        mNewCount = new TextView(ui);
        mNewCount.setTextSize(13f);
        GradientDrawable pill = new GradientDrawable();
        pill.setColor(DebugUi.themeColor(mNewCount,
                androidx.appcompat.R.attr.colorPrimary, 0xFF3D374E));
        pill.setCornerRadius(1000);
        mNewCount.setBackground(pill);
        mNewCount.setTextColor(DebugUi.themeColor(mNewCount,
                com.google.android.material.R.attr.colorOnPrimary, 0xFFFFFFFF));
        mNewCount.setPadding(dp(14), dp(6), dp(14), dp(6));
        mNewCount.setVisibility(android.view.View.GONE);
        mNewCount.setOnClickListener(v -> scrollToBottom());
        FrameLayout.LayoutParams nlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        nlp.bottomMargin = dp(8);
        listBody.addView(mNewCount, nlp);
        mLogPage.addView(listBody, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout buttons = new LinearLayout(ui);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.END);
        MaterialButton copy = DebugUi.textButton(ui, "复制");
        copy.setOnClickListener(v -> copyAll());
        buttons.addView(copy);
        MaterialButton export = DebugUi.textButton(ui, "导出");
        export.setOnClickListener(v -> mCallbacks.onExport());
        buttons.addView(export);
        MaterialButton clear = DebugUi.textButton(ui, "清空");
        clear.setOnClickListener(v -> {
            mLog.clear();
            mLastId = 0;
            reload();
        });
        buttons.addView(clear);
        mLogPage.addView(buttons, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        mVariables = new DebugVariablesPage(activity, inspector);
        mVariables.setVisibility(View.GONE);
        body.addView(mVariables, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        setContentView(root);
        
        int height = (int) (activity.getResources().getDisplayMetrics().heightPixels * SHEET_HEIGHT);
        root.getLayoutParams().height = height;
        root.getLayoutParams().width = ViewGroup.LayoutParams.MATCH_PARENT;
        root.requestLayout();

        View sheet = findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (sheet != null) {
            sheet.setBackground(DebugUi.sheetBackground(activity));
            
            ViewGroup.LayoutParams sheetLp = sheet.getLayoutParams();
            if (sheetLp != null && sheetLp.width != ViewGroup.LayoutParams.MATCH_PARENT) {
                sheetLp.width = ViewGroup.LayoutParams.MATCH_PARENT;
                sheet.setLayoutParams(sheetLp);
            }
        }

        mListener = new DebugLog.Listener() {
            @Override
            public void onLogChanged(DebugLog log, int added) {
                
                DebugLogDialog.this.onLogChanged();
            }
        };
    }

    private void onLogChanged() {
        
        if (mPending) return;
        mPending = true;
        mMain.postDelayed(mFlush, FLUSH_INTERVAL_MS);
    }

    private void flush() {
        mPending = false;
        if (!isShowing()) return;
        if (mLog.clearCount() != mClearSeen) {
            mClearSeen = mLog.clearCount();
            reload();
            return;
        }
        trimDropped();
        append();
    }

    
    private void trimDropped() {
        long first = mLog.firstId();
        if (first == mFirstId) return;
        mFirstId = first;
        if (first == 0 || mAdapter.getItemCount() == 0) return;
        int n = 0;
        for (DebugLog.Entry e : mAdapter.getItems()) {
            if (e.id >= first) break;
            n++;
        }
        if (n > 0) mAdapter.removeFirst(n);
    }

    private void addButton(int id, String text) {
        MaterialButton b = new MaterialButton(mUi, null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle);
        b.setId(id);
        b.setText(text);
        b.setTextSize(13f);
        
        b.setInsetLeft(0);
        b.setInsetRight(0);
        mFilter.addView(b, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    @Override
    protected void onStart() {
        super.onStart();
        
        if (getWindow() != null) {
            getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        try {
            
            BottomSheetBehavior<?> behavior = getBehavior();
            behavior.setSkipCollapsed(true);
            behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        } catch (Throwable ignored) {
            
        }
        mLog.addListener(mListener);
        mLastId = mLog.lastId();
        mClearSeen = mLog.clearCount();
        reload();
    }

    @Override
    protected void onStop() {
        mLog.removeListener(mListener);
        mMain.removeCallbacks(mFlush);
        mPending = false;
        super.onStop();
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setCanceledOnTouchOutside(true);
    }

    
    private void reload() {
        mAdapter.replace(mLog.query(mLevel, keyword()));
        mFirstId = mLog.firstId();
        mUnseen = 0;
        updateNewCount();
        scrollToBottom();
    }

    
    private void append() {
        List<DebugLog.Entry> added = mLog.after(mLastId);
        if (added.isEmpty()) return;
        mLastId = added.get(added.size() - 1).id;
        String kw = DebugLog.normalizeKeyword(keyword());
        ArrayList<DebugLog.Entry> visible = new ArrayList<>();
        for (DebugLog.Entry e : added) {
            if (mLevel >= 0 && e.level != mLevel) continue;
            if (kw != null && !DebugLog.matches(e, kw)) continue;
            visible.add(e);
        }
        if (visible.isEmpty()) return;
        int start = mAdapter.getItemCount();
        mAdapter.addAll(visible);
        mAdapter.notifyItemRangeInserted(start, visible.size());
        if (mAtBottom) {
            scrollToBottom();
        } else {
            mUnseen += visible.size();
            updateNewCount();
        }
    }

    private void scrollToBottom() {
        int n = mAdapter.getItemCount();
        if (n > 0) mList.scrollToPosition(n - 1);
        mAtBottom = true;
        mUnseen = 0;
        updateNewCount();
    }

    private void updateNewCount() {
        if (mUnseen > 0 && !mAtBottom) {
            mNewCount.setText("↓ " + mUnseen + " 条新日志");
            mNewCount.setVisibility(android.view.View.VISIBLE);
        } else {
            mNewCount.setVisibility(android.view.View.GONE);
        }
    }

    private String keyword() {
        return mSearch.getText() == null ? null : mSearch.getText().toString();
    }

    private void updateTitle(int shown) {
        String t = "共 " + mLog.size() + " 条";
        if (shown != mLog.size()) t += "，筛选后 " + shown + " 条";
        long dropped = mLog.getDropped();
        if (dropped > 0) t += "，更早的 " + dropped + " 条已丢弃";
        mTitle.setText(t);
    }

    private void copyText(String text, String toast) {
        ClipboardManager cm =
                (ClipboardManager) getContext().getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("debug", text));
        Toast.makeText(getContext(), toast, Toast.LENGTH_SHORT).show();
    }

    private void copyAll() {
        List<DebugLog.Entry> items = mAdapter.getItems();
        StringBuilder sb = new StringBuilder();
        for (DebugLog.Entry e : items) sb.append(DebugLog.formatLine(e)).append('\n');
        copyText(sb.toString(), "已复制 " + items.size() + " 条");
    }

    int dp(int v) {
        return Math.round(v * getContext().getResources().getDisplayMetrics().density);
    }

    
    private final class LogAdapter extends RecyclerView.Adapter<LogAdapter.Holder> {

        private final List<DebugLog.Entry> mItems = new ArrayList<>();
        
        private int mErrorColor;
        private int mWarnColor;
        private int mTextColor;
        private int mTimeColor;
        private int mErrorBg;

        private void resolveColors(View anchor) {
            mErrorColor = themeColor(anchor, androidx.appcompat.R.attr.colorError, 0xFFB3261E);
            mWarnColor = themeColor(anchor, androidx.appcompat.R.attr.colorAccent, 0xFF8A5700);
            mTextColor = themeColor(anchor, android.R.attr.textColorPrimary, 0xFF202020);
            mTimeColor = themeColor(anchor, android.R.attr.textColorSecondary, 0xFF777777);
            mErrorBg = (mErrorColor & 0x00FFFFFF) | 0x22000000;
        }

        
        private int themeColor(View anchor, int attr, int def) {
            return DebugUi.themeColor(anchor, attr, def);
        }

        List<DebugLog.Entry> getItems() {
            return mItems;
        }

        void replace(List<DebugLog.Entry> items) {
            mItems.clear();
            mItems.addAll(items);
            notifyDataSetChanged();
            updateTitle(mItems.size());
        }

        void addAll(List<DebugLog.Entry> items) {
            mItems.addAll(items);
            updateTitle(mItems.size());
        }

        void removeFirst(int count) {
            mItems.subList(0, count).clear();
            notifyItemRangeRemoved(0, count);
            updateTitle(mItems.size());
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Context c = parent.getContext();
            LinearLayout row = new LinearLayout(c);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(dp(10), dp(6), dp(10), dp(6));
            TextView head = new TextView(c);
            head.setTextSize(12f);
            head.setTypeface(Typeface.MONOSPACE);
            row.addView(head, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            TextView message = new TextView(c);
            message.setTextSize(13f);
            message.setTypeface(Typeface.MONOSPACE);
            message.setTextIsSelectable(true);
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            mlp.topMargin = dp(2);
            row.addView(message, mlp);
            resolveColors(row);
            return new Holder(row, head, message);
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            DebugLog.Entry e = mItems.get(position);
            
            StringBuilder head = new StringBuilder(DebugLog.formatTime(e.time))
                    .append("  [").append(DebugLog.levelName(e.level)).append(']');
            if (!e.source.isEmpty()) head.append(' ').append(e.source).append(':');
            h.head.setText(head);
            h.head.setTextColor(e.level == DebugLog.LEVEL_ERROR ? mErrorColor
                    : e.level == DebugLog.LEVEL_WARN ? mWarnColor : mTimeColor);
            h.message.setText(e.message);
            h.message.setTextColor(e.level == DebugLog.LEVEL_ERROR ? mErrorColor : mTextColor);
            h.itemView.setBackgroundColor(
                    e.level == DebugLog.LEVEL_ERROR ? mErrorBg : android.graphics.Color.TRANSPARENT);
            h.itemView.setOnClickListener(v -> copyText(e.message, "已复制"));
            h.itemView.setOnLongClickListener(v -> {
                copyText(DebugLog.formatLine(e), "已复制整行");
                return true;
            });
        }

        @Override
        public int getItemCount() {
            return mItems.size();
        }

        class Holder extends RecyclerView.ViewHolder {
            final TextView head;
            final TextView message;

            Holder(android.view.View v, TextView head, TextView message) {
                super(v);
                this.head = head;
                this.message = message;
            }
        }
    }
}

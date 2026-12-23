package com.briarlua.debug;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Typeface;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;
import java.util.List;

final class DebugVariablesPage extends LinearLayout {

    private static final int MAX_DEPTH = 8;

    private final LuaInspector mInspector;
    private final ArrayList<Object> mPath = new ArrayList<>();
    private final TextView mPathView;
    private final EditText mSearch;
    private final RecyclerView mList;
    private final MaterialButton mBack;
    private final ArrayList<LuaInspector.Row> mRows = new ArrayList<>();
    private final RowAdapter mAdapter;

    DebugVariablesPage(Context context, LuaInspector inspector) {
        super(context);
        mInspector = inspector;
        setOrientation(VERTICAL);
        mAdapter = new RowAdapter(mRows);

        int pad = DebugUi.dp(this, 12);
        setPadding(pad, 0, pad, DebugUi.dp(this, 4));

        mPathView = new TextView(context);
        mPathView.setTextSize(12f);
        mPathView.setTypeface(Typeface.MONOSPACE);
        mPathView.setTextColor(DebugUi.themeColor(this, android.R.attr.textColorSecondary,
                0xFF888888));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.topMargin = DebugUi.dp(this, 8);
        plp.bottomMargin = DebugUi.dp(this, 4);
        addView(mPathView, plp);

        mSearch = DebugUi.makeSearch(getContext(), "搜索名称或内容");
        mSearch.addTextChangedListener(new TextWatcher() {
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
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.bottomMargin = DebugUi.dp(this, 6);
        addView(mSearch, slp);

        mList = new RecyclerView(context);
        mList.setLayoutManager(new LinearLayoutManager(getContext()));
        mList.setAdapter(mAdapter);
        addView(mList, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        
        LinearLayout buttons = new LinearLayout(context);
        buttons.setOrientation(HORIZONTAL);
        buttons.setGravity(Gravity.END);
        mBack = DebugUi.textButton(context, "返回上级");
        mBack.setOnClickListener(v -> {
            if (!mPath.isEmpty()) {
                mPath.remove(mPath.size() - 1);
                reload();
            }
        });
        buttons.addView(mBack);
        MaterialButton copy = DebugUi.textButton(context, "复制本层");
        copy.setOnClickListener(v -> {
            StringBuilder sb = new StringBuilder();
            for (LuaInspector.Row r : mRows) {
                sb.append(r.keyText).append(" = ").append(r.valueText).append('\n');
            }
            copyText(sb.toString());
        });
        buttons.addView(copy);
        addView(buttons, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    
    void refresh() {
        reload();
    }

    private void reload() {
        if (Looper.myLooper() != Looper.getMainLooper()) return;
        List<LuaInspector.Row> rows = mInspector.listTable(mPath, keyword());
        mRows.clear();
        boolean truncated = false;
        if (rows == null) {
            
            if (!mPath.isEmpty()) {
                mPath.remove(mPath.size() - 1);
                rows = mInspector.listTable(mPath, keyword());
            }
        }
        if (rows != null) {
            mRows.addAll(rows);
            truncated = mInspector.isLastTruncated();
        }
        mAdapter.notifyDataSetChanged();
        mList.scrollToPosition(0);

        StringBuilder path = new StringBuilder("_G");
        for (Object k : mPath) {
            path.append(k instanceof Long ? "[" + k + "]" : "." + k);
        }
        path.append("  ·  ").append(mRows.size()).append(" 条");
        if (truncated) path.append("（仅前 ").append(LuaInspector.MAX_ROWS).append(" 项）");
        mPathView.setText(path);
        mBack.setVisibility(mPath.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private String keyword() {
        return mSearch.getText() == null ? null : mSearch.getText().toString();
    }

    private void copyText(String text) {
        ClipboardManager cm =
                (ClipboardManager) getContext().getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("debug", text));
        Toast.makeText(getContext(), "已复制", Toast.LENGTH_SHORT).show();
    }

    
    private final class RowAdapter extends RecyclerView.Adapter<RowAdapter.Holder> {

        private final List<LuaInspector.Row> mRows;

        RowAdapter(List<LuaInspector.Row> rows) {
            mRows = rows;
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Context c = parent.getContext();
            LinearLayout row = new LinearLayout(c);
            row.setOrientation(VERTICAL);
            row.setPadding(DebugUi.dp(row, 10), DebugUi.dp(row, 6), DebugUi.dp(row, 10),
                    DebugUi.dp(row, 6));
            TextView key = new TextView(c);
            key.setTextSize(12f);
            key.setTypeface(Typeface.MONOSPACE);
            key.setTextColor(DebugUi.themeColor(key, android.R.attr.textColorSecondary,
                    0xFF777777));
            row.addView(key, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            TextView value = new TextView(c);
            value.setTextSize(13f);
            value.setTypeface(Typeface.MONOSPACE);
            value.setTextColor(DebugUi.themeColor(value, android.R.attr.textColorPrimary,
                    0xFF202020));
            LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            vlp.topMargin = DebugUi.dp(row, 2);
            row.addView(value, vlp);
            return new Holder(row, key, value);
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            LuaInspector.Row row = mRows.get(position);
            h.key.setText(row.keyText + (row.expandable ? " ▸" : ""));
            h.value.setText(row.valueText);
            h.itemView.setOnClickListener(v -> {
                if (row.expandable && mPath.size() < MAX_DEPTH) {
                    mPath.add(row.key);
                    reload();
                } else {
                    copyText(row.keyText + " = " + row.valueText);
                }
            });
        }

        @Override
        public int getItemCount() {
            return mRows.size();
        }

        class Holder extends RecyclerView.ViewHolder {
            final TextView key;
            final TextView value;

            Holder(@NonNull android.view.View v, TextView key, TextView value) {
                super(v);
                this.key = key;
                this.value = value;
            }
        }
    }
}

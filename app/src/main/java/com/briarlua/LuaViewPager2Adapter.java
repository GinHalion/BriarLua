package com.briarlua;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

@Keep
public class LuaViewPager2Adapter extends RecyclerView.Adapter<LuaViewPager2Adapter.VH> {

    private static final String TAG = "LuaViewPager2Adapter";

    private final List<View> views = new ArrayList<>();
    private final List<String> titles = new ArrayList<>();

    private final Handler mMainHandler = new Handler(Looper.getMainLooper());

    @Keep
    public static class VH extends RecyclerView.ViewHolder {
        public VH(@NonNull View itemView) {
            super(itemView);
        }
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        FrameLayout container = new FrameLayout(parent.getContext());
        container.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        return new VH(container);
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        FrameLayout container = (FrameLayout) holder.itemView;
        container.removeAllViews();
        if (position < 0 || position >= views.size()) {
            Log.w(TAG, "onBindViewHolder 越界: position=" + position
                    + ", size=" + views.size());
            return;
        }
        View page = views.get(position);
        if (page == null) return;
        if (page.getParent() instanceof ViewGroup) {
            ((ViewGroup) page.getParent()).removeView(page);
        }
        container.addView(page);
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position,
                                 @NonNull List<Object> payloads) {
        if (payloads != null && payloads.contains("title")) return;
        super.onBindViewHolder(holder, position, payloads);
    }

    @Override
    public void onViewRecycled(@NonNull VH holder) {
        if (holder.itemView instanceof FrameLayout) {
            ((FrameLayout) holder.itemView).removeAllViews();
        }
    }

    @Override
    public int getItemCount() {
        return views.size();
    }

    public void add(@NonNull View view) {
        add(view, null);
    }

    public void add(@NonNull View view, @Nullable String title) {
        runOnMain(() -> {
            views.add(view);
            titles.add(title != null ? title : "No Title");
            notifyItemInserted(views.size() - 1);
        });
    }

    public void insert(int index, @NonNull View view, @Nullable String title) {
        runOnMain(() -> {
            int idx = index;
            if (idx < 0) idx = 0;
            if (idx > views.size()) idx = views.size();
            views.add(idx, view);
            titles.add(idx, title != null ? title : "No Title");
            notifyItemInserted(idx);
        });
    }

    public void remove(int index) {
        runOnMain(() -> {
            if (index < 0 || index >= views.size()) return;
            views.remove(index);
            titles.remove(index);
            notifyItemRemoved(index);
        });
    }

    public void remove(@NonNull View view) {
        runOnMain(() -> {
            int index = views.indexOf(view);
            if (index < 0) return;
            views.remove(index);
            titles.remove(index);
            notifyItemRemoved(index);
        });
    }

    public void clear() {
        runOnMain(() -> {
            int size = views.size();
            if (size == 0) return;
            views.clear();
            titles.clear();
            notifyItemRangeRemoved(0, size);
        });
    }

    public void setTitle(int index, @Nullable String title) {
        runOnMain(() -> {
            if (index < 0 || index >= titles.size()) return;
            titles.set(index, title != null ? title : "No Title");
            notifyItemChanged(index, "title");
        });
    }

    @Nullable
    public String getTitle(int index) {
        return (index >= 0 && index < titles.size()) ? titles.get(index) : "No Title";
    }

    @Nullable
    public View getItem(int index) {
        return (index >= 0 && index < views.size()) ? views.get(index) : null;
    }

    private void runOnMain(Runnable r) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            r.run();
        } else {
            mMainHandler.post(() -> {
                try {
                    r.run();
                } catch (Throwable t) {
                    Log.e(TAG, "post", t);
                }
            });
        }
    }
}

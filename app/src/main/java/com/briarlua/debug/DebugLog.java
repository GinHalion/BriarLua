package com.briarlua.debug;

import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Calendar;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public final class DebugLog {

    public static final int LEVEL_PRINT = 0;
    public static final int LEVEL_WARN = 1;
    public static final int LEVEL_ERROR = 2;

    public static final int DEFAULT_CAPACITY = 2000;

    public static final int MAX_MESSAGE_LENGTH = 4000;

    public static final int MAX_QUERY_RESULT = DEFAULT_CAPACITY;

    public static final class Entry {

        public final long id;

        public final long time;

        public final int level;

        public final String source;
        public final String message;

        Entry(long id, long time, int level, String source, String message) {
            this.id = id;
            this.time = time;
            this.level = level;
            this.source = source;
            this.message = message;
        }
    }

    public interface Listener {
        void onLogChanged(DebugLog log, int added);
    }

    private final ArrayDeque<Entry> mEntries = new ArrayDeque<>();
    private final int mCapacity;
    private final long[] mCounts = new long[3];
    private final List<Listener> mListeners = new CopyOnWriteArrayList<>();
    private long mSeq;
    private long mDropped;
    private long mClearCount;

    public DebugLog() {
        this(DEFAULT_CAPACITY);
    }

    public DebugLog(int capacity) {
        mCapacity = Math.max(10, capacity);
    }

    public void add(int level, String source, String message) {
        add(level, source, message, System.currentTimeMillis());
    }

    void add(int level, String source, String message, long time) {
        if (level < LEVEL_PRINT) {
            level = LEVEL_PRINT;
        } else if (level > LEVEL_ERROR) {
            level = LEVEL_ERROR;
        }
        String text = sanitize(message);
        String src = source == null ? "" : source;
        synchronized (this) {

            Entry e = new Entry(++mSeq, time, level, src, text);
            mEntries.addLast(e);
            if (mEntries.size() > mCapacity) {
                mEntries.pollFirst();
                mDropped++;
            }
            mCounts[level]++;
        }
        notifyChanged(1);
    }

    public void addListener(Listener l) {
        if (l != null && !mListeners.contains(l)) mListeners.add(l);
    }

    public void removeListener(Listener l) {
        mListeners.remove(l);
    }

    private void notifyChanged(int added) {
        for (Listener l : mListeners) {
            try {
                l.onLogChanged(this, added);
            } catch (Throwable ignored) {

            }
        }
    }

    public void clear() {
        synchronized (this) {
            mEntries.clear();
            Arrays.fill(mCounts, 0);
            mDropped = 0;
            mClearCount++;
        }
        notifyChanged(0);
    }

    public synchronized int size() {
        return mEntries.size();
    }

    public synchronized long getCount(int level) {
        return level >= 0 && level < mCounts.length ? mCounts[level] : 0;
    }

    public synchronized long clearCount() {
        return mClearCount;
    }

    public synchronized long firstId() {
        Entry first = mEntries.peekFirst();
        return first == null ? 0 : first.id;
    }

    public synchronized long getDropped() {
        return mDropped;
    }

    public synchronized long lastId() {
        return mSeq;
    }

    public synchronized List<Entry> snapshot() {
        return new ArrayList<>(mEntries);
    }

    public synchronized List<Entry> query(int level, String keyword) {
        String kw = normalizeKeyword(keyword);
        ArrayList<Entry> out = new ArrayList<>();
        for (Entry e : mEntries) {
            if (level >= 0 && e.level != level) continue;
            if (kw != null && !matches(e, kw)) continue;
            out.add(e);
        }
        return out;
    }

    public synchronized List<Entry> after(long afterId) {
        ArrayList<Entry> out = new ArrayList<>();
        for (Entry e : mEntries) {
            if (e.id > afterId) out.add(e);
        }
        return out;
    }

    public synchronized String exportText() {
        StringBuilder sb = new StringBuilder();
        sb.append("BriarLua 调试日志  ").append(formatDateTime(System.currentTimeMillis()))
                .append("  共 ").append(mEntries.size()).append(" 条");
        if (mDropped > 0) sb.append("（更早的 ").append(mDropped).append(" 条已被丢弃）");
        sb.append("\n\n");
        for (Entry e : mEntries) sb.append(formatLine(e)).append('\n');
        return sb.toString();
    }

    public static String formatLine(Entry e) {
        StringBuilder sb = new StringBuilder();
        sb.append(formatTime(e.time)).append(' ').append('[').append(levelName(e.level)).append(']');
        if (e.source != null && !e.source.isEmpty()) sb.append(' ').append(e.source).append(':');
        return sb.append(' ').append(e.message).toString();
    }

    public static String levelName(int level) {
        switch (level) {
            case LEVEL_ERROR:
                return "错误";
            case LEVEL_WARN:
                return "警告";
            default:
                return "输出";
        }
    }

    public static String formatTime(long time) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(time);
        return two(c.get(Calendar.HOUR_OF_DAY)) + ":" + two(c.get(Calendar.MINUTE)) + ":"
                + two(c.get(Calendar.SECOND)) + "." + three(c.get(Calendar.MILLISECOND));
    }

    public static String formatDateTime(long time) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(time);
        return c.get(Calendar.YEAR) + "-" + two(c.get(Calendar.MONTH) + 1) + "-"
                + two(c.get(Calendar.DAY_OF_MONTH)) + " " + two(c.get(Calendar.HOUR_OF_DAY))
                + ":" + two(c.get(Calendar.MINUTE)) + ":" + two(c.get(Calendar.SECOND));
    }

    private static String two(int v) {
        return v < 10 ? "0" + v : Integer.toString(v);
    }

    private static String three(int v) {
        return v < 10 ? "00" + v : v < 100 ? "0" + v : Integer.toString(v);
    }

    static String normalizeKeyword(String keyword) {
        if (keyword == null) return null;
        String k = keyword.trim().toLowerCase();
        return k.isEmpty() ? null : k;
    }

    static boolean matches(Entry e, String kw) {
        return (e.source != null && e.source.toLowerCase().contains(kw))
                || (e.message != null && e.message.toLowerCase().contains(kw));
    }

    static String sanitize(String message) {
        String msg = message == null ? "nil" : message;
        if (msg.indexOf('\0') >= 0) msg = msg.replace("\0", "");
        int len = msg.length();
        if (len <= MAX_MESSAGE_LENGTH) return msg;
        int cut = len - MAX_MESSAGE_LENGTH;
        int head = MAX_MESSAGE_LENGTH * 2 / 3;
        int tail = MAX_MESSAGE_LENGTH - head;
        return msg.substring(0, head) + "\n…（省略 " + cut + " 个字符）…\n" + msg.substring(len - tail);
    }
}

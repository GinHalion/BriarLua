package com.briarlua.debug;

import com.luajava.LuaException;
import com.luajava.LuaState;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

public final class LuaInspector {

    
    public static final int MAX_ROWS = 300;
    
    private static final int MAX_COUNT = 2000;
    
    private static final int MAX_STRING = 160;
    
    private static final int MAX_OBJECT = 160;

    
    public static final class Row {
        
        public final Object key;
        public final String keyText;
        public final String valueText;
        
        public final boolean expandable;

        Row(Object key, String keyText, String valueText, boolean expandable) {
            this.key = key;
            this.keyText = keyText;
            this.valueText = valueText;
            this.expandable = expandable;
        }
    }

    private final LuaState mL;
    private boolean mLastTruncated;

    public LuaInspector(LuaState L) {
        mL = L;
    }

    
    public List<Row> listGlobals(String keyword) {
        return listTable(new ArrayList<Object>(), keyword);
    }

        public List<Row> listTable(List<Object> path, String keyword) {
        synchronized (mL) {
            int base = mL.getTop();
            try {
                int type = pushPath(path);
                if (type != LuaState.LUA_TTABLE) return null;
                String kw = DebugLog.normalizeKeyword(keyword);
                ArrayList<Row> rows = new ArrayList<>();
                boolean truncated = false;
                int table = absIndex(-1);
                mL.pushNil();
                while (nextTable(table) != 0) {
                    if (rows.size() >= MAX_ROWS) {
                        truncated = true;
                        break;
                    }
                    Object key = keyToObject(-2);
                    if (key != null) {
                        String keyText = keyText(key);
                        String valueText = describe(-1);
                        if (kw == null || keyText.toLowerCase().contains(kw)
                                || valueText.toLowerCase().contains(kw)) {
                            rows.add(new Row(key, keyText, valueText,
                                    mL.type(-1) == LuaState.LUA_TTABLE));
                        }
                    }
                    mL.pop(1);
                }
                Collections.sort(rows, new Comparator<Row>() {
                    @Override
                    public int compare(Row a, Row b) {
                        return a.keyText.compareTo(b.keyText);
                    }
                });
                mLastTruncated = truncated;
                return rows;
            } catch (Throwable e) {
                return null;
            } finally {
                mL.setTop(base);
            }
        }
    }

    
    public boolean isLastTruncated() {
        synchronized (mL) {
            return mLastTruncated;
        }
    }

        private int pushPath(List<Object> path) {
        int base = mL.getTop();
        mL.pushGlobalTable();
        for (Object key : path) {
            if (mL.type(-1) != LuaState.LUA_TTABLE) {
                mL.setTop(base);
                return LuaState.LUA_TNONE;
            }
            pushKey(key);
            mL.rawGet(-2);
            mL.remove(-2);
        }
        return mL.type(-1);
    }

    private void pushKey(Object key) {
        if (key instanceof Long) {
            mL.pushInteger((Long) key);
        } else {
            mL.pushString(key.toString());
        }
    }

    
    private Object keyToObject(int idx) {
        int type = mL.type(idx);
        if (type == LuaState.LUA_TSTRING) return mL.toString(idx);
        if (type == LuaState.LUA_TNUMBER) {
            return mL.isInteger(idx) ? Long.valueOf(mL.toInteger(idx)) : null;
        }
        return null;
    }

    private static String keyText(Object key) {
        if (key instanceof Long) {
            long v = (Long) key;
            return "[" + v + "]";
        }
        return (String) key;
    }

    
    public String describe(int idx) {
        try {
            switch (mL.type(idx)) {
                case LuaState.LUA_TNIL:
                    return "nil";
                case LuaState.LUA_TBOOLEAN:
                    return mL.toBoolean(idx) ? "true" : "false";
                case LuaState.LUA_TNUMBER:
                    return mL.toString(idx);
                case LuaState.LUA_TSTRING:
                    return quote(mL.toString(idx));
                case LuaState.LUA_TTABLE:
                    return tableText(idx);
                case LuaState.LUA_TFUNCTION:
                    return "function";
                case LuaState.LUA_TUSERDATA:
                    return userdataText(idx);
                case LuaState.LUA_TTHREAD:
                    return "thread";
                case LuaState.LUA_TLIGHTUSERDATA:
                    return "lightuserdata";
                default:
                    return mL.typeName(mL.type(idx));
            }
        } catch (Throwable e) {
            return "<无法读取: " + e.getClass().getSimpleName() + ">";
        }
    }

    private static String quote(String s) {
        if (s == null) return "\"\"";
        StringBuilder sb = new StringBuilder("\"");
        int n = Math.min(s.length(), MAX_STRING);
        for (int i = 0; i < n; i++) {
            char c = s.charAt(i);
            if (c == '\n') {
                sb.append("\\n");
            } else if (c == '\r') {
                sb.append("\\r");
            } else if (c == '\t') {
                sb.append("\\t");
            } else if (c == '"') {
                sb.append("\\\"");
            } else if (c < 0x20) {
                sb.append(String.format("\\x%02x", (int) c));
            } else {
                sb.append(c);
            }
        }
        if (s.length() > MAX_STRING) sb.append("…");
        return sb.append('"').toString();
    }

    private String tableText(int idx) {
        idx = absIndex(idx);
        int count = 0;
        mL.pushNil();
        while (nextTable(idx) != 0) {
            count++;
            mL.pop(1);
            if (count >= MAX_COUNT) break;
        }
        String len = "";
        try {
            
            if (mL.isTable(idx)) {
                long n = mL.objLen(idx);
                if (n > 0 && n <= MAX_COUNT) len = ", #" + n;
            }
        } catch (Throwable ignored) {
            len = "";
        }
        return "table (" + (count >= MAX_COUNT ? "超过 " + MAX_COUNT : count) + " 项" + len + ")";
    }

        private int absIndex(int idx) {
        return idx > 0 ? idx : mL.getTop() + idx + 1;
    }

        private int nextTable(int idx) {
        if (!mL.isTable(idx)) return 0;
        return mL.next(idx);
    }

    private String userdataText(int idx) {
        if (!mL.isObject(idx)) return "userdata";
        Object o;
        try {
            o = mL.getObjectFromUserdata(idx);
        } catch (LuaException e) {
            return "userdata";
        }
        if (o == null) return "null";
        String cls = o instanceof Class ? ((Class<?>) o).getName() : o.getClass().getName();
        String s;
        try {
            s = String.valueOf(o);
        } catch (Throwable e) {
            s = "<toString 失败: " + e.getClass().getSimpleName() + ">";
        }
        
        if (s.equals(cls + "@" + Integer.toHexString(System.identityHashCode(o)))) return cls;
        if (s.length() > MAX_OBJECT) s = s.substring(0, MAX_OBJECT) + "…";
        return cls + ": " + s;
    }

        public String printText(int idx) {
        int base = mL.getTop();
        try {
            idx = absIndex(idx);
            if (mL.type(idx) == LuaState.LUA_TSTRING) return mL.toString(idx);
            if (mL.type(idx) != LuaState.LUA_TTABLE) return describe(idx);
            StringBuilder sb = new StringBuilder("{");
            int shown = 0;
            boolean more = false;
            mL.pushNil();
            while (nextTable(idx) != 0) {
                if (shown >= 5) {
                    more = true;
                    break;
                }
                Object key = keyToObject(-2);
                String value = describe(-1);
                if (shown > 0) sb.append(", ");
                boolean sequential = key instanceof Long && (Long) key == shown + 1;
                if (sequential) {
                    sb.append(value);
                } else if (key != null) {
                    sb.append(keyText(key)).append("=").append(value);
                }
                shown++;
                
                mL.pop(1);
            }
            if (more) sb.append(", …");
            return sb.append("}").toString();
        } catch (Throwable e) {
            return describe(idx);
        } finally {
            mL.setTop(base);
        }
    }
}

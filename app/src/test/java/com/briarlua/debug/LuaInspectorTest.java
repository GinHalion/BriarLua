package com.briarlua.debug;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.luajava.LuaException;
import com.luajava.LuaState;
import com.luajava.LuaStateFactory;

import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * LuaInspector 在真实 Lua 虚拟机上的回归：遍历表时先压入 nil 再用相对下标取表，
 * 原生 lua_next 会对 nil 解引用，整个进程被 SIGSEGV 杀掉（1.1.9.6 调试面板「变量」的崩溃）。
 * 这些用例在主机版 libluajava 上运行；没有主机版库时跳过。
 */
public class LuaInspectorTest {

    private LuaState mL;
    private LuaInspector mInspector;

    @BeforeClass
    public static void loadNative() {
        boolean ok;
        try {
            System.loadLibrary("luajava");
            ok = true;
        } catch (Throwable e) {
            ok = false;
        }
        Assume.assumeTrue("host build of libluajava is not available", ok);
    }

    @Before
    public void createState() throws LuaException {
        mL = LuaStateFactory.newLuaState();
        mL.openLibs();
        mL.openLuajava();
        mL.LdoString("t = {1, 'two', x = 10, sub = {y = 'v'}, f = function() end, u = nil}");
        mInspector = new LuaInspector(mL);
    }

    @After
    public void closeState() {
        if (mL != null && !mL.isClosed()) mL.close();
    }

    private static LuaInspector.Row find(List<LuaInspector.Row> rows, String key) {
        for (LuaInspector.Row r : rows) {
            if (key.equals(r.keyText)) return r;
        }
        return null;
    }

    @Test
    public void globalsContainTablesAndDoNotCrash() {
        List<LuaInspector.Row> rows = mInspector.listTable(new ArrayList<Object>(), null);
        assertNotNull(rows);
        // 标准库的表（string / math / package）与项目的表都要能列出来，值文本是表的大小
        for (String name : new String[] {"string", "math", "package", "t"}) {
            LuaInspector.Row r = find(rows, name);
            assertNotNull(name, r);
            assertTrue(name + ": " + r.valueText, r.valueText.startsWith("table ("));
            assertTrue(name, r.expandable);
        }
    }

    @Test
    public void nestedTableAndValueTexts() {
        ArrayList<Object> path = new ArrayList<Object>();
        path.add("t");
        List<LuaInspector.Row> rows = mInspector.listTable(path, null);
        assertEquals("[1] = 1", find(rows, "[1]").keyText + " = " + find(rows, "[1]").valueText);
        assertEquals("\"two\"", find(rows, "[2]").valueText);
        assertEquals("10", find(rows, "x").valueText);
        assertEquals("function", find(rows, "f").valueText);
        assertEquals("table (1 项)", find(rows, "sub").valueText);
        assertTrue(find(rows, "sub").expandable);
    }

    @Test
    public void keywordFilterAndNonTablePath() {
        List<LuaInspector.Row> rows = mInspector.listTable(new ArrayList<Object>(), "MATH");
        assertNotNull(find(rows, "math"));
        assertEquals(null, find(rows, "string"));
        for (LuaInspector.Row r : rows) {
            assertTrue(r.keyText.toLowerCase().contains("math") || r.valueText.toLowerCase().contains("math"));
        }
        ArrayList<Object> path = new ArrayList<Object>();
        path.add("t");
        path.add("x");
        // 路径指向的不是表
        assertEquals(null, mInspector.listTable(path, null));
    }

    @Test
    public void printTextShowsFullStrings() throws LuaException {
        // print 的字符串参数必须原样完整输出：不能走 describe（加引号且截到 160 字符）
        mL.LdoString("s = string.rep('0123456789', 60)"); // 600 字符
        mL.getGlobal("s");
        assertEquals(600, mInspector.printText(-1).length());
        assertEquals("0123456789", mInspector.printText(-1).substring(0, 10));
        mL.pop(1);
        mL.getGlobal("t");
        // 表内字符串值仍按 describe 预览（变量页语义），print 正文不受影响
        mL.pop(1);
    }

    @Test
    public void printTextForTables() {
        mL.getGlobal("t");
        String text = mInspector.printText(-1);
        mL.pop(1);
        assertTrue(text, text.startsWith("{1, \"two\""));
        // 嵌套的表只显示大小，展开看内容要用变量面板
        assertTrue(text, text.contains("sub=table (1 项)"));
        assertTrue(text, text.contains("x=10"));
        mL.getGlobal("string");
        // 超过 5 项的表只列前 5 项
        String big = mInspector.printText(-1);
        assertTrue(big, big.startsWith("{") && big.endsWith(", …}"));
        mL.pop(1);
        mL.getGlobal("print");
        assertEquals("function", mInspector.printText(-1));
        mL.pop(1);
    }

    @Test
    public void stackIsRestoredAfterEveryRead() {
        int base = mL.getTop();
        mInspector.listTable(new ArrayList<Object>(), null);
        assertEquals(base, mL.getTop());
        mL.getGlobal("t");
        int withTable = mL.getTop();
        mInspector.printText(-1);
        assertEquals(withTable, mL.getTop());
        mL.pop(1);
        assertEquals(base, mL.getTop());
    }
}

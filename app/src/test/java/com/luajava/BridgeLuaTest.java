package com.luajava;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public class BridgeLuaTest {

    public static class Tagged {
        Object tag;
        int count;
        Tagged peer;

        public void setTag(Object tag) {
            this.tag = tag;
        }

        public Object getTag() {
            return tag;
        }

        public void setCount(int count) {
            this.count = count;
        }

        public int getCount() {
            return count;
        }

        public void setPeer(Tagged peer) {
            this.peer = peer;
        }
    }

    public static class Named {
        String name;

        public void setName(String name) {
            this.name = name;
        }

        public String getName() {
            return name;
        }
    }

    public static int luaopen_bridge(LuaState L) {
        L.pushInteger(4242);
        L.setGlobal("loaded_by_javaclass");
        return 0;
    }

    private LuaState mL;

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
    public void createState() {
        mL = LuaStateFactory.newLuaState();
        mL.openLibs();
        mL.openLuajava();
    }

    @After
    public void closeState() {
        if (mL != null && !mL.isClosed()) mL.close();
    }

    private void run(String src) throws LuaException {
        int r = mL.LdoString(src);
        if (r != 0) {
            String msg = mL.toString(-1);
            mL.pop(1);
            throw new LuaException(msg);
        }
    }

    private String failure(String src) throws LuaException {
        int r = mL.LdoString(src);
        if (r == 0) {
            return null;
        }
        String msg = mL.toString(-1);
        mL.pop(1);
        return msg;
    }

    private void push(String name, Object o) throws LuaException {
        mL.pushJavaObject(o);
        mL.setGlobal(name);
    }

    private long globalInteger(String name) throws LuaException {
        mL.getGlobal(name);
        long v = mL.toInteger(-1);
        mL.pop(1);
        return v;
    }

    private boolean globalBoolean(String name) throws LuaException {
        mL.getGlobal(name);
        boolean v = mL.toBoolean(-1);
        mL.pop(1);
        return v;
    }

    @Test
    public void setTagWithIntegersKeepsEveryValue() throws LuaException {
        Tagged a = new Tagged(), b = new Tagged(), c = new Tagged();
        push("a", a);
        push("b", b);
        push("c", c);
        run("a.setTag(1001) b.setTag(1002) c.setTag(1003) ra = a.getTag() rb = b.getTag() rc = c.getTag()");
        assertEquals(1001L, a.tag);
        assertEquals(1002L, b.tag);
        assertEquals(1003L, c.tag);
        assertEquals(1001L, globalInteger("ra"));
        assertEquals(1002L, globalInteger("rb"));
        assertEquals(1003L, globalInteger("rc"));
    }

    @Test
    public void setTagWithFloatsKeepsEveryValue() throws LuaException {
        Tagged a = new Tagged(), b = new Tagged();
        push("a", a);
        push("b", b);
        run("a.setTag(1.5) b.setTag(2.5)");
        assertEquals(1.5d, a.tag);
        assertEquals(2.5d, b.tag);
    }

    @Test
    public void setTagWithMixedArgumentTypesKeepsEveryValue() throws LuaException {

        Tagged a = new Tagged();
        push("a", a);
        run("a.setTag('k') a.setTag(7) a.setTag(2.5) a.setTag(true)");
        assertEquals(Boolean.TRUE, a.tag);
        run("a.setTag('k')");
        assertEquals("k", a.tag);
        run("a.setTag(7)");
        assertEquals(7L, a.tag);
        run("a.setTag(2.5)");
        assertEquals(2.5d, a.tag);
        run("a.setTag(true)");
        assertEquals(Boolean.TRUE, a.tag);
    }

    @Test
    public void propertySetterKeepsObjectValues() throws LuaException {

        Tagged a = new Tagged(), b = new Tagged();
        push("a", a);
        push("b", b);
        run("a.tag = 5 b.tag = 6 a.count = 7 b.count = 8");
        assertEquals(5L, a.tag);
        assertEquals(6L, b.tag);
        assertEquals(7, a.count);
        assertEquals(8, b.count);
    }

    @Test
    public void primitiveAndStringParametersStillWork() throws LuaException {
        Tagged t = new Tagged();
        Named n = new Named();
        push("t", t);
        push("n", n);
        run("t.setCount(3) t.setCount(4.0) t.setCount(5) n.setName('x') n.setName('y')");
        assertEquals(5, t.count);
        assertEquals("y", n.name);
    }

    @Test
    public void separateButEqualObjectsKeepSeparateState() throws LuaException {

        List<String> x = new ArrayList<String>();
        List<String> y = new ArrayList<String>();
        push("x", x);
        push("y", y);
        run("same = rawequal(x, y)");
        assertFalse(globalBoolean("same"));
        run("x.add('one') x.add('two')");
        assertEquals(2, x.size());
        assertEquals(0, y.size());
        run("y.add('other')");
        assertEquals(2, x.size());
        assertEquals(1, y.size());
    }

    @Test
    public void sameObjectIsPushedAsOneValue() throws LuaException {

        Tagged a = new Tagged();
        push("a", a);
        push("a2", a);
        run("same = rawequal(a, a2)");
        assertTrue(globalBoolean("same"));
    }

    @Test
    public void colonCallsAreAcceptedWhenPlainResolutionFails() throws LuaException {
        Tagged t = new Tagged();
        push("t", t);
        run("t.setCount(1)");
        run("t:setCount(3)");
        assertEquals(3, t.count);
        run("c = t:getCount()");
        assertEquals(3L, globalInteger("c"));
        run("r = t:setCount(4)");
        assertEquals(4, t.count);
        assertTrue(globalBoolean("r"));
        run("same = rawequal(r, t)");
        assertTrue(globalBoolean("same"));
        run("t:setTag(7)");
        assertEquals(7L, t.tag);
        run("t:setTag('k')");
        assertEquals("k", t.tag);
    }

    @Test
    public void dotCallPassingTheReceiverItselfIsUnchanged() throws LuaException {

        Tagged a = new Tagged(), b = new Tagged();
        push("a", a);
        push("b", b);
        run("a.setPeer(a)");
        assertTrue(a.peer == a);

        run("a:setPeer(b)");
        assertTrue(a.peer == b);
    }

    @Test
    public void loadLibCallsAJavaLibraryEntryPoint() throws LuaException {
        run("r = luajava.loadLib('com.luajava.BridgeLuaTest', 'luaopen_bridge')");
        assertEquals(0L, globalInteger("r"));
        assertEquals(4242L, globalInteger("loaded_by_javaclass"));
    }

    @Test
    public void assigningATableToASetterCallsItWithTheTableValues() throws LuaException {

        Tagged t = new Tagged();
        push("t", t);
        run("t.count = {5}");
        assertEquals(5, t.count);
    }

    @Test
    public void assigningATableToAnUnknownMemberRaisesACleanError() throws Exception {
        Tagged t = new Tagged();
        push("t", t);
        run("ok, err = pcall(function() t.unknownMember = {1, 2} end)");
        assertFalse(globalBoolean("ok"));

        run("t.setCount(3)");
        assertEquals(3, t.count);

        final CountDownLatch locked = new CountDownLatch(1);
        Thread other = new Thread(new Runnable() {
            @Override
            public void run() {
                synchronized (mL) {
                    locked.countDown();
                }
            }
        });
        other.start();
        assertTrue(locked.await(10, TimeUnit.SECONDS));
        other.join(10000);
    }

    @Test
    public void pcallWithANonStringErrorLeavesTheStackBalanced() throws LuaException {
        run("function fail() error({code = 1}) end");
        LuaObject f = mL.getLuaObject("fail");
        int before = mL.getTop();
        for (int i = 0; i < 3; i++) {
            try {
                f.call();
                fail("a failing call must throw");
            } catch (LuaException expected) {

            }
        }
        assertEquals(before, mL.getTop());
    }

    @Test
    public void unmatchedArgumentsStillReportTheCandidates() throws LuaException {
        Tagged t = new Tagged();
        push("t", t);
        String msg = failure("t.setCount('x')");
        assertTrue(msg, msg != null && msg.contains("Invalid Parameters") && msg.contains("setCount(int)"));
        msg = failure("t:setCount('x')");
        assertTrue(msg, msg != null && msg.contains("Invalid Parameters") && msg.contains("setCount(int)"));
        msg = failure("t.setCount()");
        assertTrue(msg, msg != null && msg.contains("Invalid Parameters"));
        assertEquals(0, t.count);
        try {
            run("t.nosuch()");
            fail("unknown method must fail");
        } catch (LuaException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("nosuch"));
        }
    }
}

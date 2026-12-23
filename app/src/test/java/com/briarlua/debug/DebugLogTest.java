package com.briarlua.debug;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

public class DebugLogTest {

    @Test
    public void keepsNewestEntriesWithinCapacity() {
        DebugLog log = new DebugLog(100);
        for (int i = 0; i < 250; i++) log.add(DebugLog.LEVEL_PRINT, "page", "m" + i);
        assertEquals(100, log.size());
        assertEquals(150, log.getDropped());
        List<DebugLog.Entry> all = log.snapshot();
        assertEquals("m150", all.get(0).message);
        assertEquals("m249", all.get(99).message);
        assertEquals(250, log.getCount(DebugLog.LEVEL_PRINT));
    }

    @Test
    public void filtersByLevelAndKeyword() {
        DebugLog log = new DebugLog();
        log.add(DebugLog.LEVEL_PRINT, "Home", "loaded");
        log.add(DebugLog.LEVEL_WARN, "Home", "Slow 120ms");
        log.add(DebugLog.LEVEL_ERROR, "onTabSelected", "attempt to index a nil value");
        assertEquals(3, log.query(-1, null).size());
        assertEquals(2, log.query(-1, "home").size());
        assertEquals(1, log.query(DebugLog.LEVEL_ERROR, null).size());
        assertEquals(1, log.query(DebugLog.LEVEL_WARN, "slow").size());
        assertEquals(1, log.query(-1, "NIL VALUE").size());
        assertEquals(0, log.query(DebugLog.LEVEL_ERROR, "loaded").size());

        assertEquals(0, log.query(9, null).size());
        assertEquals(3, log.query(-1, "   ").size());
    }

    @Test
    public void firstIdFollowsDroppedEntries() {
        DebugLog log = new DebugLog(10);
        for (int i = 0; i < 15; i++) log.add(DebugLog.LEVEL_PRINT, "p", "m" + i);
        assertEquals(6, log.firstId());
        assertEquals(15, log.lastId());
        assertEquals(5, log.getDropped());
        assertEquals(0, log.clearCount());
        log.clear();
        assertEquals(0, log.firstId());
        assertEquals(1, log.clearCount());
        log.add(DebugLog.LEVEL_PRINT, "p", "again");
        assertEquals(16, log.firstId());
    }

    @Test
    public void appendsIncrementallyById() {
        DebugLog log = new DebugLog();
        log.add(DebugLog.LEVEL_PRINT, "p", "a");
        long first = log.lastId();
        log.add(DebugLog.LEVEL_PRINT, "p", "b");
        log.add(DebugLog.LEVEL_ERROR, "p", "c");
        List<DebugLog.Entry> added = log.after(first);
        assertEquals(2, added.size());
        assertEquals("b", added.get(0).message);
        assertEquals("c", added.get(1).message);
        assertTrue(added.get(0).id > first);
        assertTrue(log.after(log.lastId()).isEmpty());
    }

    @Test
    public void clearsEverything() {
        DebugLog log = new DebugLog();
        log.add(DebugLog.LEVEL_ERROR, "p", "x");
        final AtomicInteger calls = new AtomicInteger();
        DebugLog.Listener l = new DebugLog.Listener() {
            @Override
            public void onLogChanged(DebugLog log, int added) {
                calls.incrementAndGet();
            }
        };
        log.addListener(l);
        log.addListener(l);
        log.add(DebugLog.LEVEL_PRINT, "p", "y");
        assertEquals(1, log.firstId());
        assertEquals(1, log.getCount(DebugLog.LEVEL_ERROR));
        log.clear();
        assertEquals(0, log.size());
        assertEquals(0, log.getCount(DebugLog.LEVEL_ERROR));
        assertEquals(0, log.getDropped());
        assertEquals(0, log.firstId());
        assertEquals(1, log.clearCount());
        assertEquals(2, calls.get());
        assertEquals(2, log.lastId());
        log.removeListener(l);
        log.add(DebugLog.LEVEL_PRINT, "p", "z");
        assertEquals(2, calls.get());
    }

    @Test
    public void listenerFailureDoesNotBreakTheHost() {
        DebugLog log = new DebugLog();
        final AtomicInteger ok = new AtomicInteger();
        log.addListener(new DebugLog.Listener() {
            @Override
            public void onLogChanged(DebugLog log, int added) {
                throw new RuntimeException("boom");
            }
        });
        log.addListener(new DebugLog.Listener() {
            @Override
            public void onLogChanged(DebugLog log, int added) {
                ok.incrementAndGet();
            }
        });
        log.add(DebugLog.LEVEL_PRINT, "p", "x");
        assertEquals(1, log.size());
        assertEquals(1, ok.get());
    }

    @Test
    public void sanitizesMessages() {
        DebugLog log = new DebugLog();
        log.add(DebugLog.LEVEL_PRINT, null, null);
        log.add(DebugLog.LEVEL_PRINT, "p", "a\0b");
        List<DebugLog.Entry> all = log.snapshot();
        assertEquals("nil", all.get(0).message);
        assertEquals("", all.get(0).source);
        assertEquals("ab", all.get(1).message);

        StringBuilder big = new StringBuilder();
        for (int i = 0; i < DebugLog.MAX_MESSAGE_LENGTH * 2; i++) big.append('x');
        big.setCharAt(0, 'H');
        big.setCharAt(big.length() - 1, 'T');
        log.add(DebugLog.LEVEL_PRINT, "p", big.toString());
        String cut = log.snapshot().get(2).message;
        assertTrue(cut.length() < big.length());
        assertTrue(cut.startsWith("H"));
        assertTrue(cut.endsWith("T"));
        assertTrue(cut.contains("省略"));
    }

    @Test
    public void formatsLines() {
        DebugLog log = new DebugLog();

        java.util.Calendar c = java.util.Calendar.getInstance();
        c.set(2026, java.util.Calendar.DECEMBER, 23, 12, 1, 1);
        c.set(java.util.Calendar.MILLISECOND, 234);
        log.add(DebugLog.LEVEL_ERROR, "onTabSelected", "boom", c.getTimeInMillis());
        DebugLog.Entry e = log.snapshot().get(0);
        assertEquals("12:01:01.234", DebugLog.formatTime(e.time));
        assertEquals("12:01:01.234 [错误] onTabSelected: boom", DebugLog.formatLine(e));
        c.set(java.util.Calendar.HOUR_OF_DAY, 0);
        c.set(java.util.Calendar.MINUTE, 0);
        c.set(java.util.Calendar.SECOND, 3);
        c.set(java.util.Calendar.MILLISECOND, 4);
        log.add(DebugLog.LEVEL_PRINT, "", "plain", c.getTimeInMillis());
        assertEquals("00:00:03.004 [输出] plain", DebugLog.formatLine(log.snapshot().get(1)));
        String text = log.exportText();
        assertTrue(text.contains("共 2 条"));
        assertTrue(text.contains("[输出]"));
        assertEquals("警告", DebugLog.levelName(DebugLog.LEVEL_WARN));
    }

    @Test
    public void concurrentWritersKeepEveryEntry() throws InterruptedException {
        final DebugLog log = new DebugLog(100000);
        final int threads = 8, perThread = 2000;
        final CountDownLatch start = new CountDownLatch(1);
        List<Thread> workers = new ArrayList<Thread>();
        for (int t = 0; t < threads; t++) {
            final int id = t;
            Thread th = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        start.await();
                    } catch (InterruptedException e) {
                        return;
                    }
                    for (int i = 0; i < perThread; i++) {
                        log.add(DebugLog.LEVEL_PRINT, "t" + id, "m" + i);
                    }
                }
            });
            th.start();
            workers.add(th);
        }
        start.countDown();
        for (Thread th : workers) th.join(30000);
        assertEquals(threads * perThread, log.size());
        assertEquals(threads * perThread, log.getCount(DebugLog.LEVEL_PRINT));
        long prev = 0;
        for (DebugLog.Entry e : log.snapshot()) {
            assertTrue(e.id > prev);
            prev = e.id;
        }
    }
}

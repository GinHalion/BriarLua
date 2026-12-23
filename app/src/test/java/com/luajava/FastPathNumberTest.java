package com.luajava;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import org.junit.Test;

public class FastPathNumberTest {

    private static class Tagged {
        Object tag;

        public void setTag(Object tag) {
            this.tag = tag;
        }

        public void setCount(int count) {
        }
    }

    @Test
    public void objectParameterKeepsTheBoxedNumber() throws Exception {
        Class<?> p = Tagged.class.getMethod("setTag", Object.class).getParameterTypes()[0];

        assertEquals(1002L, LuaJavaAPI.fastPathNumber(null, p, 1002L));
        Object d = LuaJavaAPI.fastPathNumber(null, p, 1.5d);
        assertEquals(1.5d, d);
    }

    @Test
    public void convertedValueWinsAndOtherTargetsStayNull() throws Exception {
        Class<?> p = Tagged.class.getMethod("setCount", int.class).getParameterTypes()[0];
        Integer converted = 7;
        assertSame(converted, LuaJavaAPI.fastPathNumber(converted, p, 7L));

        assertNull(LuaJavaAPI.fastPathNumber(null, CharSequence.class, 7L));
        assertNull(LuaJavaAPI.fastPathNumber(null, int.class, 7L));
    }
}

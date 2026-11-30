package com.luajava;

import com.android.cglib.proxy.MethodInterceptor;
import com.android.cglib.proxy.MethodProxy;
import com.androlua.LuaContext;

import java.lang.reflect.Method;


public class LuaMethodInterceptor implements MethodInterceptor {
    private final LuaContext mContext;
    private LuaObject obj;

    public LuaMethodInterceptor(LuaObject obj) {
        this.obj = obj;
        mContext = obj.getLuaState().getContext();
    }

    @Override
    public Object intercept(Object object, Object[] args, MethodProxy methodProxy) throws Exception {
        // LuaState 已关闭（页面退出后晚到回调）时安全返回默认值，
        // 避免对已 close 的状态继续 call 造成整进程崩溃（与 LuaInvocationHandler 同防线）
        if (obj == null || obj.L == null || obj.L.isClosed())
            return defaultReturnValue(methodProxy.getOriginalMethod().getReturnType());
        synchronized (obj.L) {
            if (obj.L.isClosed())
                return defaultReturnValue(methodProxy.getOriginalMethod().getReturnType());
            Method method = methodProxy.getOriginalMethod();
            String methodName = method.getName();
            LuaObject func;
            if (obj.isFunction()) {
                func = obj;
            } else {
                func = obj.getField(methodName);
            }
            Class<?> retType = method.getReturnType();

            if (func.isNil()) {
                if (retType.equals(boolean.class) || retType.equals(Boolean.class))
                    return false;
                else if (retType.isPrimitive() || Number.class.isAssignableFrom(retType))
                    return LuaState.defaultNumberValue(retType);
                else
                    return null;
            }
            Object[] na = new Object[args.length + 1];
            System.arraycopy(args,0,na,1,args.length);
            na[0]=new SuperCall(object,methodProxy);
            args=na;
            Object ret = null;
            try {
                if (retType.equals(Void.class) || retType.equals(void.class)) {
                    func.call(args);
                    ret = null;
                } else {
                    ret = func.call(args);
                    if (ret != null && ret instanceof Double) {
                        ret = LuaState.convertLuaNumber((Double) ret, retType);
                    } else if (ret instanceof Long
                            && (retType.isPrimitive() || Number.class.isAssignableFrom(retType))) {
                        ret = LuaState.convertLuaNumber((Long) ret, retType);
                    } else if (ret instanceof Number
                            && (retType.isPrimitive() || Number.class.isAssignableFrom(retType))) {
                        ret = LuaState.convertLuaNumber((Number) ret, retType);
                    }
                }
            } catch (LuaException e) {
                mContext.sendError(methodName, e);
            }
            if (ret == null)
                if (retType.equals(boolean.class) || retType.equals(Boolean.class))
                    return false;
                else if (retType.isPrimitive() || Number.class.isAssignableFrom(retType))
                    return LuaState.defaultNumberValue(retType);
            return ret;
        }
    }

    /** LuaState 已关闭/函数未实现时的按类型默认返回值（与 LuaInvocationHandler 同实现） */
    private static Object defaultReturnValue(Class<?> retType) {
        if (retType.equals(void.class) || retType.equals(Void.class))
            return null;
        if (retType.equals(boolean.class) || retType.equals(Boolean.class))
            return Boolean.FALSE;
        if (retType.equals(int.class) || retType.equals(Integer.class))
            return 0;
        if (retType.equals(long.class) || retType.equals(Long.class))
            return 0L;
        if (retType.equals(double.class) || retType.equals(Double.class))
            return 0.0;
        if (retType.equals(float.class) || retType.equals(Float.class))
            return 0.0f;
        if (retType.equals(short.class) || retType.equals(Short.class))
            return (short) 0;
        if (retType.equals(byte.class) || retType.equals(Byte.class))
            return (byte) 0;
        if (retType.equals(char.class) || retType.equals(Character.class))
            return (char) 0;
        if (Number.class.isAssignableFrom(retType))
            return 0;
        return null;
    }

    private class SuperCall implements LuaMetaTable{

        private final Object mObject;
        private final MethodProxy mMethodProxy;

        public SuperCall(Object obj, MethodProxy methodProxy){
            mObject =obj;
            mMethodProxy=methodProxy;
        }

        @Override
        public Object __call(Object... arg) throws LuaException {
            return mMethodProxy.invokeSuper(mObject,arg);
        }

        @Override
        public Object __index(String key) {
            return null;
        }

        @Override
        public void __newIndex(String key, Object value) {

        }
    }
}

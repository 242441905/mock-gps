package com.dsh.mockgps;

import java.lang.reflect.Method;

/**
 * Shizuku.newProcess 在 API 13 里被 @RestrictTo 标注，Kotlin 编译器会直接拒绝调用，
 * 这里用 Java + 反射绕开编译期检查，运行时仍是同一个方法。
 */
public final class ShizukuShell {

    private ShizukuShell() {
    }

    public static Process exec(String cmd) throws Exception {
        Class<?> shizuku = Class.forName("rikka.shizuku.Shizuku");
        Method m = shizuku.getMethod(
                "newProcess",
                String[].class,
                String[].class,
                String.class
        );
        Object result = m.invoke(null, new String[]{"sh", "-c", cmd}, null, null);
        return (Process) result;
    }
}

package com.dsh.mockgps;

import java.lang.reflect.Method;

/**
 * Shizuku.newProcess 在 API 13 里是 private static：
 *
 * <pre>
 * private static ShizukuRemoteProcess newProcess(String[] cmd, String[] env, String dir)
 * </pre>
 *
 * 所以普通 getMethod 找不到，必须 getDeclaredMethod + setAccessible。
 * 官方注释说明它计划在 API 14 移除，届时改用 transactRemote / bindUserService。
 */
public final class ShizukuShell {

    private ShizukuShell() {
    }

    public static Process exec(String cmd) throws Exception {
        Class<?> shizuku = Class.forName("rikka.shizuku.Shizuku");
        Method m = shizuku.getDeclaredMethod(
                "newProcess",
                String[].class,
                String[].class,
                String.class
        );
        m.setAccessible(true);
        Object result = m.invoke(null, new String[]{"sh", "-c", cmd}, null, null);
        return (Process) result;
    }
}

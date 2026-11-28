package com.dsh.mockgps

import android.content.pm.PackageManager
import rikka.shizuku.Shizuku

/**
 * Shizuku 通道：借 shell 权限执行 appops，
 * 把本应用加入「允许模拟位置」名单，省掉手动进开发者选项那一步。
 */
object ShizukuHelper {

    fun isRunning(): Boolean = try {
        Shizuku.pingBinder()
    } catch (t: Throwable) {
        false
    }

    fun hasPermission(): Boolean = try {
        Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (t: Throwable) {
        false
    }

    /** 状态一句话描述，给 UI 用 */
    fun statusText(pkg: String): String = when {
        !isRunning() -> "Shizuku 未运行"
        !hasPermission() -> "Shizuku 已连接，未授权"
        isMockAllowed(pkg) -> "已允许模拟位置"
        else -> "已连接，尚未放开模拟位置"
    }

    /** 读取当前 appops 状态 */
    fun isMockAllowed(pkg: String): Boolean = try {
        val out = exec("appops get $pkg android:mock_location")
        out.contains("allow", ignoreCase = true) && !out.contains("deny", ignoreCase = true)
    } catch (t: Throwable) {
        false
    }

    /** 放开模拟位置 */
    fun allowMock(pkg: String): Result<String> = runCatching {
        exec("appops set $pkg android:mock_location allow").also {
            if (!isMockAllowed(pkg)) error("写入后校验失败：$it")
        }
        "已允许模拟位置"
    }

    /** 收回权限 */
    fun denyMock(pkg: String): Result<String> = runCatching {
        exec("appops set $pkg android:mock_location deny")
        "已收回模拟位置权限"
    }

    private fun exec(cmd: String): String {
        val process = Shizuku.newProcess(
            arrayOf("sh", "-c", cmd),
            null,
            null
        )
        val stdout = process.inputStream.bufferedReader().use { it.readText() }
        val stderr = process.errorStream.bufferedReader().use { it.readText() }
        val code = process.waitFor()
        if (code != 0) error("exit=$code ${stderr.ifBlank { stdout }}")
        return stdout.ifBlank { stderr }
    }
}

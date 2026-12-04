package com.dsh.mockgps

import android.content.Context

/** 轻量偏好存储 */
object Prefs {
    private const val NAME = "mockgps_prefs"

    /** 悬浮窗形态：0=关闭 1=幽灵 2=迷你 3=HUD */
    private const val KEY_FLOAT_MODE = "float_mode"

    private fun sp(ctx: Context) = ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    fun floatMode(ctx: Context): Int = sp(ctx).getInt(KEY_FLOAT_MODE, 2)

    fun setFloatMode(ctx: Context, mode: Int) {
        sp(ctx).edit().putInt(KEY_FLOAT_MODE, mode).apply()
    }
}

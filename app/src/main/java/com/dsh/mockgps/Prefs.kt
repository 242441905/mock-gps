package com.dsh.mockgps

import android.content.Context

/** 轻量偏好存储 */
object Prefs {
    private const val NAME = "mockgps_prefs"
    private const val KEY_FLOAT = "float_window"
    private const val KEY_FLOAT_STYLE = "float_style"

    private fun sp(ctx: Context) = ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    fun floatOn(ctx: Context): Boolean = sp(ctx).getBoolean(KEY_FLOAT, true)
    fun setFloatOn(ctx: Context, v: Boolean) {
        sp(ctx).edit().putBoolean(KEY_FLOAT, v).apply()
    }
}

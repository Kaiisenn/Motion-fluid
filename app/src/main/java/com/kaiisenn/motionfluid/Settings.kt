package com.kaiisenn.motionfluid

import android.content.Context
import android.content.SharedPreferences

fun prefs(context: Context): SharedPreferences =
    context.getSharedPreferences("motion_fluid", Context.MODE_PRIVATE)

fun loadCalibration(context: Context): Calibration = prefs(context).let {
    Calibration(it.getFloat("offset_x", 0f), it.getFloat("offset_y", 0f), it.getFloat("scale", 1f))
}

fun saveCalibration(context: Context, c: Calibration) {
    prefs(context).edit()
        .putFloat("offset_x", c.offsetX)
        .putFloat("offset_y", c.offsetY)
        .putFloat("scale", c.scale)
        .apply()
}

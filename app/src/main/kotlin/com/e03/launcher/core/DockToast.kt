package com.e03.launcher.core

import android.content.Context
import android.view.Gravity
import android.widget.Toast

fun dockToast(context: Context, text: String, duration: Int = Toast.LENGTH_SHORT) {
    val dm = context.resources.displayMetrics
    Toast.makeText(context, text, duration).apply {
        setGravity(Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL, 0,
            (116f * Design.scaleFor(dm.widthPixels, dm.heightPixels)).toInt())
        show()
    }
}

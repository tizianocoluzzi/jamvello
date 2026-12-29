package com.jamvello.sensors

import android.app.Activity
import android.os.Bundle
import android.view.WindowManager

/** Keeps the test app visible: Android withholds location from apps in the background. */
class ForegroundActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
}

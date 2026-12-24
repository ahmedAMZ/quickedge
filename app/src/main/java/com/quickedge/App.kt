package com.quickedge

import android.app.Application

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        // listing the cameras is slow: keep it off the main thread so the app starts faster
        Thread { Torch.init(this) }.apply { priority = Thread.MIN_PRIORITY }.start()
        Apps.watchPackages(this)
        Privileges.detect()
    }
}

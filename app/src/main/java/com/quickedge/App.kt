package com.quickedge

import android.app.Application

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        Torch.init(this)
        Privileges.detect()
    }
}

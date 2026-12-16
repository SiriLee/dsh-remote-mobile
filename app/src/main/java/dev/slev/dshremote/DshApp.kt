package dev.slev.dshremote

import android.app.Application

class DshApp : Application() {
    override fun onCreate() {
        super.onCreate()
        if (getProcessName() == packageName) {
            DshEngine.start(this)
        }
    }
}

package com.example.shizukucopier

import android.app.Application

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        ServiceBridge.init(this)
    }
}

package com.signalmedia.app

import android.app.Application
import com.signalmedia.app.data.SettingsRepository

class SignalMediaApp : Application() {

    lateinit var settingsRepository: SettingsRepository
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        settingsRepository = SettingsRepository(this)
    }

    companion object {
        lateinit var instance: SignalMediaApp
            private set
    }
}

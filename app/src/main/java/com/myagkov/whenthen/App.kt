package com.myagkov.whenthen

import android.app.Application
import com.myagkov.whenthen.data.Store
import com.myagkov.whenthen.event.Geofences
import com.myagkov.whenthen.event.Notifier
import com.myagkov.whenthen.event.Updates

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        Language.init(this)
        Notifier.createChannels(this)
        Geofences.sync(this)
        Updates.schedule(this)
    }
}

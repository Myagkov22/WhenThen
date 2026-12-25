package com.myagkov.whenthen

import android.app.Application
import com.myagkov.whenthen.data.Store
import com.myagkov.whenthen.event.Geofences
import com.myagkov.whenthen.event.Notifier
import com.myagkov.whenthen.event.Updates
import com.myagkov.whenthen.event.WifiMonitor
import java.io.File

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        Language.init(this)
        Notifier.createChannels(this)
        // Копія на новому телефоні пам'ятає зони зі старого, а система їх не знає.
        // Файл у noBackupFilesDir на новий телефон не переноситься.
        val here = File(noBackupFilesDir, "here")
        Geofences.sync(this, force = !here.exists())
        runCatching { here.createNewFile() }
        Updates.schedule(this)
        Store.recallSeen(tr(R.string.log_wifi_on))
        WifiMonitor.remember(this)
    }
}

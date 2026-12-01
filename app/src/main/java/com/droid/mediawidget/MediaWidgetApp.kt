package com.droid.mediawidget

import android.app.Application
import com.droid.mediawidget.service.SystemVolumeObserver

class MediaWidgetApp : Application() {
    override fun onCreate() {
        super.onCreate()
        runCatching { SystemVolumeObserver.register(this) }
    }
}

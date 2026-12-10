package com.videodownloader.app

import android.app.Application
import org.schabi.newpipe.extractor.NewPipe

class VdApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        AppLog.init(this)
        try {
            NewPipe.init(OkHttpDownloader.instance)
            AppLog.log("app", "Saitube started, NewPipe extractor ready")
        } catch (t: Throwable) {
            AppLog.log("app", "NewPipe init failed: ${t.message}")
        }
        DownloadEngine.init(this)
    }
}

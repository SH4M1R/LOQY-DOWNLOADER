package com.loqy.downloader

import android.app.Application

class LoqyApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        DownloadData.init(this)
    }
}

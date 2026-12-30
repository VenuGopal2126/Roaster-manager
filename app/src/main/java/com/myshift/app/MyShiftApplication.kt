package com.myshift.app

import android.app.Application
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader

class MyShiftApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        // Safely initialize PDFBox offline font & resource loader
        runCatching {
            PDFBoxResourceLoader.init(applicationContext)
        }
    }
}

package com.bekti.sift.diag

import android.util.Log

/** Logs to logcat under one tag per part of the app. */
class Logger(private val tag: String) {
    fun info(message: String) = Log.i("Sift/$tag", message)

    fun warn(message: String, error: Throwable? = null) = Log.w("Sift/$tag", message, error)
}

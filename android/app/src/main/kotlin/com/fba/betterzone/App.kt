package com.fba.betterzone

import android.app.Activity
import android.app.Application
import android.os.Bundle

class App : Application(), Application.ActivityLifecycleCallbacks {
    private var started = 0

    /** True while one of the app's screens is showing. */
    val isVisible: Boolean get() = started > 0

    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(this)
        HeartRate.start(this)
    }

    override fun onActivityStarted(activity: Activity) {
        if (started++ == 0) HeartRateService.appOpened()
    }

    override fun onActivityStopped(activity: Activity) {
        started--
    }

    override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}

package io.github.professorengineergit.tentako.screenshots

import androidx.work.testing.WorkManagerTestInitHelper
import io.github.professorengineergit.tentako.TentakoApplication

/** Robolectric skips WorkManager's initializer, but the app schedules work at start */
class TestApplication : TentakoApplication() {
    override fun onCreate() {
        WorkManagerTestInitHelper.initializeTestWorkManager(this)
        super.onCreate()
    }
}

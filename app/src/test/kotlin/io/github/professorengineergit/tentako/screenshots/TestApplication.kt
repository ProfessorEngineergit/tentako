package io.github.professorengineergit.tentako.screenshots

import androidx.work.testing.WorkManagerTestInitHelper
import io.github.professorengineergit.tentako.TentakoApplication

/** Robolectric does not run WorkManager's initializer, and the app schedules work at start. */
class TestApplication : TentakoApplication() {
    override fun onCreate() {
        WorkManagerTestInitHelper.initializeTestWorkManager(this)
        super.onCreate()
    }
}

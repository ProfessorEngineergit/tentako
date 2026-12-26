package io.github.professorengineergit.tentako.screenshots

import androidx.work.testing.WorkManagerTestInitHelper
import io.github.professorengineergit.tentako.TentakoApplication
import io.github.professorengineergit.tentako.data.AppGraph
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/** Robolectric skips WorkManager's initializer, but the app schedules work at start */
class TestApplication : TentakoApplication() {
    override fun onCreate() {
        WorkManagerTestInitHelper.initializeTestWorkManager(this)
        super.onCreate()
    }

    /** what still runs would fail in the middle of the next test */
    override fun onTerminate() {
        val left = AppGraph.scope.coroutineContext.job.children.toList()
        left.forEach { it.cancel() }
        runBlocking { withTimeoutOrNull(1000) { left.forEach { it.join() } } }
        super.onTerminate()
    }
}

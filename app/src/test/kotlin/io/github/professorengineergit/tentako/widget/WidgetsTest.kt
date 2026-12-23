package io.github.professorengineergit.tentako.widget

import android.app.Application
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class WidgetsTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    @Test fun everyWidgetKeepsItsKind() {
        val manager = shadowOf(AppWidgetManager.getInstance(context))
        WidgetKind.entries.forEachIndexed { i, kind ->
            manager.addBoundWidget(i + 1, AppWidgetProviderInfo().apply { provider = ComponentName(context, Widgets.receiver(kind)) })
        }
        WidgetKind.entries.forEachIndexed { i, kind ->
            assertEquals(listOf(i + 1), Widgets.ids(context, kind))
            assertEquals(kind, Widgets.kindOf(context, i + 1))
        }
    }
}

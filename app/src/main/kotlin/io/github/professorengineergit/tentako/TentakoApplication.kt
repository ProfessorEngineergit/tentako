package io.github.professorengineergit.tentako

import android.app.Application
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.widget.WidgetSync
import io.github.professorengineergit.tentako.widget.Widgets
import kotlinx.coroutines.launch

/** open so tests can set up WorkManager first */
open class TentakoApplication : Application(), coil3.SingletonImageLoader.Factory {
    override fun newImageLoader(context: coil3.PlatformContext): coil3.ImageLoader =
        coil3.ImageLoader.Builder(context)
            .components {
                add(coil3.network.okhttp.OkHttpNetworkFetcherFactory(callFactory = { AppGraph.imageHttp }))
                add(io.github.professorengineergit.tentako.features.people.markdown.SvgPictures())
            }
            .build()

    override fun attachBaseContext(base: android.content.Context) {
        super.attachBaseContext(io.github.professorengineergit.tentako.data.AppLanguage.wrap(base))
    }

    override fun onCreate() {
        super.onCreate()
        AppGraph.init(this)
        io.github.professorengineergit.tentako.ui.Onboarding.init(this, AppGraph.session.state.value != io.github.professorengineergit.tentako.data.Session.Kind.SIGNED_OUT)
        // good moment to refresh widgets; they rate-limit themselves
        AppGraph.scope.launch { if (WidgetSync.anyWidgets(this@TentakoApplication)) Widgets.refreshAll(this@TentakoApplication) }
    }
}

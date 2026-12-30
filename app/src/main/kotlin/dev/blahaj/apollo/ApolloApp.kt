package dev.blahaj.apollo

import android.app.Application
import android.util.Log
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import dev.blahaj.apollo.client.ShapeLog
import dev.blahaj.apollo.data.AppGraph

class ApolloApp : Application(), SingletonImageLoader.Factory {
    lateinit var graph: AppGraph
        private set

    val appGraph: AppGraph
        get() = graph

    /** Every AsyncImage uses this loader; it is the one that signs requests to Apollo. */
    override fun newImageLoader(context: PlatformContext): ImageLoader = graph.imageLoader

    override fun onCreate() {
        super.onCreate()
        // Field names and types only, never contents. Set before the first request.
        if (BuildConfig.DEBUG) ShapeLog.listener = { Log.i("ApolloShape", it) }
        SendingService.channels(this)
        graph = AppGraph.get(this)
    }
}

package com.example.carwithin

import android.app.Service
import android.content.Intent
import android.os.Binder
import android.os.IBinder
import com.example.carwithin.core.platform.system.SessionNotifier
import com.example.carwithin.core.session.engine.ProjectionAction
import com.example.carwithin.core.session.engine.ProjectionClient
import com.example.carwithin.core.session.engine.ProjectionEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.util.concurrent.Executors

/** Thin foreground-service shell; all projection behaviour lives in [ProjectionEngine]. */
class ProjectionService : Service() {
    inner class LocalBinder : Binder() {
        val client: ProjectionClient get() = engine
    }

    private val binder = LocalBinder()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val protocolExecutor = Executors.newSingleThreadExecutor()
    private val outputExecutor = Executors.newSingleThreadExecutor()
    private lateinit var engine: ProjectionEngine

    override fun onCreate() {
        super.onCreate()
        val container = (application as CarWithinApp).container
        val notifier = SessionNotifier(this, MainActivity::class.java)
        engine = container.createEngine(serviceScope, notifier, protocolExecutor, outputExecutor)
    }

    override fun onBind(intent: Intent): IBinder = binder

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == SessionNotifier.STOP_ACTION) {
            engine.dispatch(ProjectionAction.StopAll)
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        engine.shutdown {
            protocolExecutor.shutdownNow()
            outputExecutor.shutdownNow()
            serviceScope.cancel()
        }
        super.onDestroy()
    }
}

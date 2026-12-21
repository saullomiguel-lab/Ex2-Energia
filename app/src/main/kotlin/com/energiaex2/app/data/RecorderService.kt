package com.energiaex2.app.data

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.util.Log
import com.energiaex2.app.R
import com.energiaex2.app.car.CarRepository
import com.energiaex2.app.car.DashSystemController
import com.energiaex2.app.car.VhalDiscovery
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Mantém a leitura do carro e a gravação rodando, mesmo com a tela do app fechada. */
class RecorderService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH, "Gravação", NotificationManager.IMPORTANCE_MIN))
        val n = Notification.Builder(this, CH)
            .setSmallIcon(R.drawable.ic_stat_energia)
            .setContentTitle("Energia EX2")
            .setContentText("Gravando viagens e recargas")
            .build()
        startForeground(1, n)
        boot(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_STICKY

    companion object {
        private const val TAG = "RecorderService"
        private const val CH = "rec"
        private val bootScope = CoroutineScope(
            SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, t ->
                Log.e(TAG, "Erro no boot em segundo plano", t)
            }
        )

        fun boot(ctx: Context) {
            val app = ctx.applicationContext
            runCatching { DiagLogger.installCrashHandler(app) }
            runCatching { CarRepository.start(app) }
                .onFailure { Log.e(TAG, "CarRepository.start falhou", it) }
            runCatching { Recorder.start(app) }
                .onFailure { Log.e(TAG, "Recorder.start falhou", it) }
            runCatching { DashSystemController.start(app) }
                .onFailure { Log.e(TAG, "DashSystemController.start falhou", it) }
            runCatching { WeatherLocationManager.start(app) }
                .onFailure { Log.e(TAG, "WeatherLocationManager.start falhou", it) }
            if (com.energiaex2.app.BuildConfig.DEMO) {
                runCatching { DemoSeed.seedOnce(Db.get(app)) }
            }
            // I/O de logs e snapshot inicial rodam fora da main thread; VhalDiscovery só sob demanda.
            bootScope.launch {
                runCatching { DiagLogger.init(app) }
                    .onFailure { Log.e(TAG, "DiagLogger.init falhou", it) }
                runCatching { FieldTracker.start(app) }
                    .onFailure { Log.e(TAG, "FieldTracker.start falhou", it) }
                runCatching { VhalDiscovery.bind(app) }
                    .onFailure { Log.e(TAG, "VhalDiscovery.bind falhou", it) }
                runCatching { DiagLogger.logUiMetricsSnapshot(Db.get(app), "boot") }
                    .onFailure { Log.e(TAG, "logUiMetricsSnapshot(boot) falhou", it) }
            }
        }
        fun ensure(ctx: Context) {
            runCatching { ctx.startForegroundService(Intent(ctx, RecorderService::class.java)) }
            runCatching { boot(ctx) }
                .onFailure { Log.e(TAG, "boot falhou", it) }
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        runCatching { RecorderService.ensure(context) }
            .onFailure { Log.e("BootReceiver", "RecorderService.ensure falhou em ${intent.action}", it) }
    }
}

package com.aura.ai.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.aura.ai.R
import com.aura.ai.agent.AgentEngine
import com.aura.ai.agent.LlmClient
import com.aura.ai.data.AuraDatabase
import com.aura.ai.security.SecureSettings
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Runs bounded, user-requested tasks one at a time, then stops itself. */
class AgentService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val taskId = intent?.getLongExtra(EXTRA_TASK, -1L) ?: -1L
        if (taskId < 0) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        showNotification()
        isRunning = true
        val database = AuraDatabase.get(this)
        val engine = AgentEngine(database.dao(), LlmClient(SecureSettings(this)), applicationContext)
        scope.launch {
            mutex.withLock { engine.run(taskId) }
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    private fun showNotification() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Zerkso AI", NotificationManager.IMPORTANCE_LOW)
        )
        val notification = NotificationCompat.Builder(this, CHANNEL)
            .setContentTitle("Zerkso AI")
            .setContentText(getString(R.string.working))
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setOngoing(true)
            .build()
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        ServiceCompat.startForeground(this, 1001, notification, type)
    }

    /** Android 15 limits dataSync services; stop cleanly when told to. */
    override fun onTimeout(startId: Int, fgsType: Int) = stopSelf()

    override fun onDestroy() {
        isRunning = false
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL = "aura_agent"
        private const val EXTRA_TASK = "task_id"

        @Volatile var isRunning = false
            private set

        fun run(context: Context, taskId: Long) = ContextCompat.startForegroundService(
            context, Intent(context, AgentService::class.java).putExtra(EXTRA_TASK, taskId)
        )

        fun stop(context: Context) = context.stopService(Intent(context, AgentService::class.java))
    }
}

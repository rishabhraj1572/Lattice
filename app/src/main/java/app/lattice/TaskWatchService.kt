package app.lattice

import android.Manifest
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.lattice.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect

/** Opt-in, bounded status fetching; stopping this service NEVER interrupts remote execution. */
object TaskNotifications {
    internal const val MONITOR_CHANNEL = "task-monitor-v1"
    internal const val ALERT_CHANNEL = "task-alerts-v1"
    internal const val ONGOING_ID = 410
    internal const val ALERT_ID = 411
    internal const val STOP = "app.lattice.STOP_MONITOR"
    internal const val OPEN = "app.lattice.OPEN_TASK"
    internal const val PROFILE = "profileId"
    internal const val SCOPE = "scope"
    internal const val SESSION = "sessionId"
    internal const val SESSIONS = "sessionIds"
    internal const val MAX_WATCH_MS = 60 * 60 * 1000L
    private val _running = MutableStateFlow(false)
    val running = _running.asStateFlow()
    internal fun running(value: Boolean) { _running.value = value }
    fun allowed(context: Context): Boolean {
        if(Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context,Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
        if(!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        val manager = context.getSystemService(NotificationManager::class.java)
        return listOf(MONITOR_CHANNEL,ALERT_CHANNEL).none { manager.getNotificationChannel(it)?.importance == NotificationManager.IMPORTANCE_NONE }
    }
    fun start(context: Context,profile: ServerProfile,ids: Set<String>): Boolean {
        if(ids.isEmpty() || !allowed(context)) return false
        return try {
            // Only stable IDs cross the Intent boundary. Credentials are loaded from Keystore.
            ContextCompat.startForegroundService(context,Intent(context,TaskWatchService::class.java)
                .putExtra(PROFILE,profile.id).putExtra(SCOPE,LocalCache.scope(profile)).putExtra(SESSIONS,ids.toTypedArray()))
            true
        } catch(_: Exception) { false } // Includes background-start and exhausted-quota restrictions.
    }
    fun stop(context: Context) {
        context.stopService(Intent(context,TaskWatchService::class.java))
        context.getSystemService(NotificationManager::class.java).cancel(ALERT_ID)
    }
}

class TaskWatchService: Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watchJob: Job? = null
    private var deadline: Job? = null
    private var ledger = TaskWatchLedger(emptySet())
    private var profileId = ""
    private var profileScope = ""
    private var stopped = false
    private val refreshes = Channel<Unit>(Channel.CONFLATED)
    private val manager by lazy { getSystemService(NotificationManager::class.java) }
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onCreate() {
        super.onCreate()
        manager.createNotificationChannel(NotificationChannel(TaskNotifications.MONITOR_CHANNEL,"Task monitoring",NotificationManager.IMPORTANCE_LOW).apply {
            description = "Visible while Lattice fetches task status. Stop monitoring without stopping server work."
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        })
        manager.createNotificationChannel(NotificationChannel(TaskNotifications.ALERT_CHANNEL,"Task updates",NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Generic completion, error and approval alerts. Never includes conversation content."
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        })
    }
    override fun onStartCommand(intent: Intent?,flags: Int,startId: Int): Int {
        if(intent?.action == TaskNotifications.STOP) { finishLocally(); return START_NOT_STICKY }
        if(stopped || !TaskNotifications.allowed(this)) { finishLocally(); return START_NOT_STICKY }
        val id = intent?.getStringExtra(TaskNotifications.PROFILE).orEmpty()
        val key = intent?.getStringExtra(TaskNotifications.SCOPE).orEmpty()
        val ids = intent?.getStringArrayExtra(TaskNotifications.SESSIONS)?.filter { it.isNotBlank() && it.length <= 256 }?.take(100)?.toSet().orEmpty()
        if(id.isBlank() || key.isBlank() || ids.isEmpty()) { finishLocally(); return START_NOT_STICKY }
        if(watchJob != null && (id != profileId || key != profileScope)) { finishLocally(); return START_NOT_STICKY }
        profileId = id; profileScope = key; ledger.add(ids)
        try {
            if(Build.VERSION.SDK_INT >= 29) startForeground(TaskNotifications.ONGOING_ID,monitorNotification(),ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            else startForeground(TaskNotifications.ONGOING_ID,monitorNotification())
        } catch(_: Exception) { finishLocally(); return START_NOT_STICKY }
        TaskNotifications.running(true)
        if(watchJob != null) { refreshes.trySend(Unit); return START_NOT_STICKY }
        deadline = scope.launch { delay(TaskNotifications.MAX_WATCH_MS); finishLocally() }
        watchJob = scope.launch {
            try {
                val app = application as LatticeApplication
                if(app.settings.string("taskNotifications","false") != "true") { finishLocally(); return@launch }
                val profile = app.settings.profiles().find { it.id == profileId && LocalCache.scope(it) == profileScope }
                    ?: run { finishLocally(); return@launch }
                val client = OpenCodeApi(profile)
                var connectAttempt = 0
                while(isActive && !stopped) {
                    try { client.connect(); break } catch(c: CancellationException) { throw c } catch(x: Exception) {
                        if(x is ApiFailure && x.status in listOf(401,403) || x is javax.net.ssl.SSLException) { finishLocally(); return@launch }
                        delay((1000L shl connectAttempt.coerceAtMost(5)).coerceAtMost(30_000)); connectAttempt++
                    }
                }
                coroutineScope {
                    // A single coalesced status refresh on subscription/reconnect or approval changes.
                    // Never fetch message history, tool inputs, diffs or provider reasoning here.
                    val refreshJob = launch {
                        for(unit in refreshes) {
                            delay(150)
                            while(refreshes.tryReceive().isSuccess) { /* Coalesce a burst before reading status. */ }
                            // Bounded retries recover a failed snapshot even if SSE stays open.
                            // No timer polls a healthy connection.
                            for(attempt in 0..2) {
                                try {
                                    val before = ledger.checkpoint()
                                    val active = client.active()
                                    val approvals = client.approvals().map { it.id to it.sessionId }
                                    ledger.snapshot(active,approvals,before).forEach { alert(it) }
                                    updateOrFinish(); break
                                } catch(c: CancellationException) { throw c } catch(x: Exception) {
                                    if(x is ApiFailure && x.status in listOf(401,403) || x is javax.net.ssl.SSLException) { finishLocally(); break }
                                    if(attempt < 2) delay(1000L shl attempt)
                                }
                            }
                        }
                    }
                    try {
                        var attempt = 0
                        while(isActive && !stopped) {
                            try {
                                client.events().collect { event ->
                                    val type = event["type"].s()
                                    val data = (event["data"] ?: event["properties"]).o()
                                    val sid = data["sessionID"].s()
                                    when(type) {
                                        "lattice.connected","server.connected" -> { attempt = 0; refreshes.trySend(Unit) }
                                        "session.execution.started" -> ledger.started(sid)
                                        "session.execution.succeeded" -> terminal(sid,TaskWatchLedger.Kind.Finished)
                                        "session.execution.failed" -> terminal(sid,TaskWatchLedger.Kind.Failed)
                                        "session.execution.interrupted" -> terminal(sid,TaskWatchLedger.Kind.Interrupted)
                                        "session.idle" -> terminal(sid,TaskWatchLedger.Kind.NoLongerRunning)
                                        "session.status" -> if(data["status"].o()["type"].s() == "idle") terminal(sid,TaskWatchLedger.Kind.NoLongerRunning)
                                        else -> if(type.startsWith("permission.")) refreshes.trySend(Unit)
                                    }
                                }
                            } catch(c: CancellationException) { throw c } catch(x: Exception) {
                                if(x is ApiFailure && x.status in listOf(401,403)) { finishLocally(); break }
                                delay((1000L shl attempt.coerceAtMost(5)).coerceAtMost(30_000)); attempt++
                            }
                        }
                    } finally { refreshes.close(); refreshJob.cancel() }
                }
            } catch(c: CancellationException) { throw c } catch(_: Exception) { finishLocally() }
        }
        return START_NOT_STICKY
    }
    private fun terminal(id: String,kind: TaskWatchLedger.Kind) {
        ledger.terminal(id,kind)?.let { alert(it); updateOrFinish() }
    }
    private fun updateOrFinish() {
        if(ledger.count == 0 || !TaskNotifications.allowed(this)) finishLocally()
        else manager.notify(TaskNotifications.ONGOING_ID,monitorNotification())
    }
    private fun openTask(id: String = ""): PendingIntent {
        val intent = Intent(this,MainActivity::class.java).setAction(TaskNotifications.OPEN)
            .setData(Uri.Builder().scheme("lattice-internal").authority("task").appendPath(profileScope).appendPath(id).build())
            .putExtra(TaskNotifications.PROFILE,profileId).putExtra(TaskNotifications.SCOPE,profileScope).putExtra(TaskNotifications.SESSION,id)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(this,0,intent,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
    private fun base(channel: String) = NotificationCompat.Builder(this,channel)
        .setSmallIcon(R.drawable.ic_task_notification).setContentIntent(openTask())
        .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setOnlyAlertOnce(true).setLocalOnly(true)
    private fun monitorNotification(): Notification {
        val stop = PendingIntent.getService(this,1,Intent(this,TaskWatchService::class.java).setAction(TaskNotifications.STOP),PendingIntent.FLAG_IMMUTABLE)
        return base(TaskNotifications.MONITOR_CHANNEL).setContentTitle("Lattice task monitoring")
            .setContentText("Watching ${ledger.count} server task${if(ledger.count == 1) "" else "s"} · up to 1 hour")
            .setSubText("Stopping monitoring does not stop server work")
            .setOngoing(true).setCategory(NotificationCompat.CATEGORY_SERVICE).addAction(0,"Stop monitoring",stop).build()
    }
    private fun alert(value: TaskWatchLedger.Alert) {
        if(!TaskNotifications.allowed(this)) return
        val title = when(value.kind) {
            TaskWatchLedger.Kind.Approval -> "A task needs your approval"
            TaskWatchLedger.Kind.Finished -> "A server task finished"
            TaskWatchLedger.Kind.Failed -> "A server task reported an error"
            TaskWatchLedger.Kind.Interrupted -> "A server task was interrupted"
            TaskWatchLedger.Kind.NoLongerRunning -> "A server task is no longer running"
        }
        manager.notify(TaskNotifications.ALERT_ID,base(TaskNotifications.ALERT_CHANNEL).setContentTitle(title)
            .setContentText("Open Lattice to review. Conversation content stays in the app.")
            .setContentIntent(openTask(value.sessionId)).setAutoCancel(true).setCategory(NotificationCompat.CATEGORY_STATUS).build())
    }
    private fun finishLocally() {
        stopped = true
        watchJob?.cancel(); deadline?.cancel(); refreshes.close()
        TaskNotifications.running(false)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }
    override fun onTimeout(startId: Int,fgsType: Int) { finishLocally() }
    override fun onTaskRemoved(rootIntent: Intent?) {
        // Android only supplies this callback while this opt-in service exists.
        // Do not start a hidden service or promise cleanup after force-stop.
        (application as LatticeApplication).temporaryTaskRemoved?.invoke()
        super.onTaskRemoved(rootIntent)
    }
    override fun onDestroy() {
        TaskNotifications.running(false)
        deadline?.cancel(); scope.cancel()
        super.onDestroy()
    }
}

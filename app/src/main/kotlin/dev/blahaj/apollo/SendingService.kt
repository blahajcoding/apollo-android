package dev.blahaj.apollo

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import dev.blahaj.apollo.data.NotSent
import dev.blahaj.apollo.data.Sending
import dev.blahaj.apollo.data.SendingItem
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Keeps the app running while something is being sent. It does no work itself and ends as soon as [Sending.now] is empty. Android shows
 * its notification only when that takes more than a few seconds.
 */
class SendingService : Service() {
    private val scope = MainScope()
    private var watching = false
    private var lastStart = 0
    private var awake: PowerManager.WakeLock? = null
    private val sending: Sending get() = (application as ApolloApp).graph.sending

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStart = startId
        // Always, even when it is already over: Android ends an app that doesn't keep this promise.
        ServiceCompat.startForeground(this, SENDING_ID, sendingNotification(this, sending.now.value), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        if (awake == null) {
            awake = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "apollo:sending")
                .apply { setReferenceCounted(false) }
        }
        awake?.acquire(MOST_AWAKE_MS)
        if (!watching) {
            watching = true
            scope.launch {
                sending.now.collect { items ->
                    // Only up to the last start seen: a newer one that is still on its way keeps the service.
                    if (items.isEmpty()) stopSelf(lastStart) else show(this@SendingService, SENDING_ID, sendingNotification(this@SendingService, items))
                }
            }
        } else if (sending.now.value.isEmpty()) {
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    /** Android's daily allowance is used up. What is on its way goes on for as long as the app lives; the outbox keeps the rest. */
    override fun onTimeout(startId: Int, fgsType: Int) = stopSelf()

    override fun onDestroy() {
        scope.cancel()
        awake?.release()
        super.onDestroy()
    }

    companion object {
        private const val SENDING_ID = 1
        private const val SENDING = "sending"
        private const val NOT_SENT = "not_sent"
        private const val MOST_AWAKE_MS = 10 * 60_000L
        const val EXTRA_CHAT = "dev.blahaj.apollo.OPEN_CHAT"
        const val EXTRA_STORY = "dev.blahaj.apollo.OPEN_STORY"

        fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, SendingService::class.java))
            } catch (_: IllegalStateException) {
                // Not allowed from the background. The send still runs for as long as the app does.
            }
        }

        fun channels(context: Context) {
            NotificationManagerCompat.from(context).createNotificationChannelsCompat(
                listOf(
                    NotificationChannelCompat.Builder(SENDING, NotificationManagerCompat.IMPORTANCE_LOW)
                        .setName("Sending").setDescription("Shown while messages and stories are being sent").setShowBadge(false).build(),
                    NotificationChannelCompat.Builder(NOT_SENT, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                        .setName("Not sent").setDescription("When something couldn't be sent while Apollo was closed").build(),
                ),
            )
        }

        fun tellNotSent(context: Context, what: NotSent) {
            val key: String
            val intent = Intent(context, MainActivity::class.java)
            when (what) {
                is NotSent.ToChat -> {
                    key = "chat:${what.roomId}"
                    intent.putExtra(EXTRA_CHAT, what.roomId)
                }
                is NotSent.Story -> {
                    key = "story:${what.draftId}"
                    intent.putExtra(EXTRA_STORY, what.draftId)
                }
            }
            // Extras alone don't tell two intents apart.
            intent.setIdentifier(key)
            val story = what is NotSent.Story
            val notification = NotificationCompat.Builder(context, NOT_SENT)
                .setSmallIcon(R.drawable.ic_chat_bubble_filled)
                .setContentTitle(if (story) "Your story wasn't posted" else "Your message wasn't sent")
                .setContentText("Tap to try again")
                .setContentIntent(PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
                .setAutoCancel(true)
                .build()
            show(context, key.hashCode(), notification)
        }

        private fun sendingNotification(context: Context, items: List<SendingItem>): Notification =
            NotificationCompat.Builder(context, SENDING)
                .setSmallIcon(R.drawable.ic_chat_bubble_filled)
                .setContentTitle(items.singleOrNull()?.title ?: if (items.isEmpty()) "Sending" else "Sending ${items.size} things")
                .setProgress(0, 0, true)
                .setOngoing(true)
                .setSilent(true)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .setContentIntent(
                    PendingIntent.getActivity(
                        context,
                        0,
                        Intent(context, MainActivity::class.java).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
                        PendingIntent.FLAG_IMMUTABLE,
                    ),
                )
                .build()

        private fun show(context: Context, id: Int, notification: Notification) {
            if (!mayNotify(context)) return
            try {
                NotificationManagerCompat.from(context).notify(id, notification)
            } catch (_: SecurityException) {
                // Taken away this very moment.
            }
        }

        /** Android 12 has no such permission and needs none. */
        fun mayNotify(context: Context): Boolean = android.os.Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }
}

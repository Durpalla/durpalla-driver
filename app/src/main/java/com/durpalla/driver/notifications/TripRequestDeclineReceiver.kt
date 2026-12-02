package com.durpalla.driver.notifications

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationManagerCompat
import com.durpalla.driver.data.ServiceLocator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class TripRequestDeclineReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val requestId = intent.data?.lastPathSegment?.takeIf { it.toLongOrNull()?.let { id -> id > 0 } == true } ?: return
        val owner = intent.getStringExtra(OWNER) ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val declined = withTimeoutOrNull(8_000) {
                    val store = ServiceLocator.session
                    val session = store.session.value ?: store.restore()
                    if (session?.driverId != owner) return@withTimeoutOrNull false
                    runCatching { ServiceLocator.requests.skip(requestId) }.isSuccess
                }
                if (declined == true) NotificationManagerCompat.from(context).cancel(DeepLink.request(requestId).hashCode())
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val OWNER = "driverId"

        fun pendingIntent(context: Context, requestId: String, driverId: String): PendingIntent {
            val intent = Intent(context, TripRequestDeclineReceiver::class.java).apply {
                data = Uri.Builder().scheme("durpalla-driver").authority("decline-request").appendPath(requestId).build()
                putExtra(OWNER, driverId)
            }
            return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
    }
}

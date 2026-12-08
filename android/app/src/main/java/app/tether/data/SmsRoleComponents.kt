package app.tether.data

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.util.Log
import app.tether.TetherApp

/** The default SMS app receives SMS_DELIVER and is responsible for inserting the incoming row. */
class SmsDeliverReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as TetherApp
        val id = app.sms.insertIncoming(intent)
        if (id == null) Log.e("Tether", "SMS_DELIVER was received but the message could not be stored")
        // SmsRepo's ContentObserver publishes the inserted row asynchronously when the link is active.
    }
}

/** MMS is deliberately not decoded by Tether yet; keep this visible in setup before making it the default app. */
class MmsDeliverReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Log.w("Tether", "MMS received while Tether is default; MMS content handling is not supported")
    }
}

/** Android's quick-reply endpoint for the default SMS role. */
class RespondViaMessageService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val uri = intent?.data
        val address = uri?.schemeSpecificPart?.substringBefore('?')?.trim().orEmpty()
        val body = intent?.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
            ?: intent?.getStringExtra("sms_body")
            ?: uri?.getQueryParameter("body")
            ?: ""
        if (address.isNotBlank() && body.isNotBlank()) {
            val app = application as TetherApp
            Thread({
                val error = app.sms.send(address, body, null, System.nanoTime().toInt())
                if (error != null) Log.e("Tether", "RESPOND_VIA_MESSAGE failed: $error")
                stopSelf(startId)
            }, "sms-quick-reply").apply { isDaemon = true; start() }
        } else {
            Log.w("Tether", "RESPOND_VIA_MESSAGE ignored: recipient or body missing")
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }
}

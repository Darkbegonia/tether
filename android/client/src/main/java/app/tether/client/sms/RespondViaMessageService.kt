package app.tether.client.sms

import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.util.Log
import android.widget.Toast
import app.tether.client.ClientApp

/**
 * Android's RESPOND_VIA_MESSAGE entry point. This device is the Wi-Fi client, not the SIM owner:
 * forward the composed text through the existing encrypted Tether session to the paired SIM phone.
 */
class RespondViaMessageService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val uri = intent?.data
        val address = uri?.schemeSpecificPart?.substringBefore('?')?.trim().orEmpty()
        val body = intent?.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
            ?: intent?.getStringExtra("sms_body")
            ?: uri?.getQueryParameter("body")
            ?: ""
        val app = application as ClientApp
        app.main.post {
            if (address.isBlank() || body.isBlank()) {
                Log.w("Tether", "RESPOND_VIA_MESSAGE ignored: recipient or body missing")
            } else if (!app.identity.isPaired) {
                Toast.makeText(this, "ابتدا گوشی سیم‌کارت‌دار را جفت کنید", Toast.LENGTH_LONG).show()
            } else {
                app.state.sendSms(address, body, null)
            }
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }
}

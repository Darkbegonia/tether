package app.tether.client.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * The SMS role's protected delivery endpoint. Tether Client is designed to be the default SMS *composer*
 * on the SIM-less client phone; actual carrier SMS delivery remains on the paired SIM phone.
 */
class RemoteSmsDeliverReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Log.w("Tether", "A carrier SMS was delivered locally to the SIM-less Tether client. Use the paired SIM phone for SMS reception.")
    }
}

class RemoteMmsDeliverReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Log.w("Tether", "A local MMS was delivered to Tether Client; local MMS handling is not supported.")
    }
}

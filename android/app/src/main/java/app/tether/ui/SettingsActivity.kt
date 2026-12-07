package app.tether.ui

import app.tether.audio.CallForwardMemory
import android.os.Build
import android.content.res.ColorStateList
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.RadioButton
import app.tether.R
import app.tether.helper.CallAudio
import app.tether.helper.LocalMutes
import app.tether.helper.MicPath
import app.tether.link.Hub
import app.tether.telecom.CallRegistry
import app.tether.update.UpdateUi

/** Settings: this phone's microphone in bridged calls, its call screen, and updates. */
class SettingsActivity : Screen() {

    override fun build() {
        topBar(getString(R.string.ui_settings), true)
        microphone()

        val calls = card()
        row(calls, R.drawable.ic_ui_call, Tone.NEUTRAL, getString(R.string.ui_call_screen), getString(R.string.ui_call_screen_sub),
            end = toggle(app.prefs.getBoolean(Hub.PREF_CALL_SCREEN, true), getString(R.string.ui_call_screen)) { on ->
                app.prefs.edit().putBoolean(Hub.PREF_CALL_SCREEN, on).apply()
            })

        // Updates from GitHub Releases (#19): only when asked, or once a day if turned on.
        val up = card()
        header(up, getString(R.string.ui_updates))
        row(up, R.drawable.ic_ui_download, Tone.NEUTRAL, getString(R.string.ui_version, versionName()), UpdateUi.status(this, updater))
        UpdateUi.button(this, updater)?.let { t ->
            up.addView(chip(t) { UpdateUi.onTap(this, updater, CallRegistry.active().isNotEmpty()) },
                LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(4); bottomMargin = dp(8) })
        }
        row(up, null, Tone.NEUTRAL, getString(R.string.ui_daily_check),
            end = toggle(updater.daily, getString(R.string.ui_daily_check)) { on -> updater.daily = on })

        val lang = card()
        header(lang, getString(R.string.ui_language))
        val current = Language.get(this)
        for (tag in listOf("") + Language.TAGS) {
            val r = row(lang, null, Tone.NEUTRAL, if (tag.isEmpty()) getString(R.string.ui_same_as_phone) else Language.nativeName(tag)) {
                Language.set(this, tag)
                if (Build.VERSION.SDK_INT < 33) recreate()
            }
            r.addView(radio(tag == current), 0, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(8); gravity = Gravity.CENTER_VERTICAL })
        }

        githubFooter()
    }

    /**
     * The phone's own microphone during bridged calls (issue #2): by default a redirect audio mode takes it out of the
     * call where the phone allows it (MicPath); muting it is opt-in, since on some phones that also mutes the iPhone.
     * Under the choices: what it does on this phone, what it did in the last call, and whether your voice got through.
     */
    private fun microphone() {
        val c = card()
        header(c, getString(R.string.ui_mic_title))
        val canMute = LocalMutes.canMute(CallAudio.silence)
        val helper = app.hub.audio.helperStatus()
        val path = helper.optString("micPath")
        val isMuted = path == "muted" || path == "off"
        row(c, if (canMute) R.drawable.ic_ui_mic_off else R.drawable.ic_ui_warning,
            if (canMute) Tone.OK else Tone.WARN,
            getString(if (canMute) R.string.mic_host_off_title else R.string.mic_host_unavailable),
            getString(if (canMute) R.string.mic_host_off_sub else R.string.mic_host_unavailable_sub))
        val state = when {
            path == "muted" -> getString(R.string.mic_host_state_muted)
            path == "off" -> getString(R.string.mic_host_state_redirected)
            path == "open" -> getString(R.string.mic_host_state_open)
            else -> getString(R.string.mic_host_state_pending)
        }
        c.addView(text(state, 12f, if (isMuted) R.color.ok else R.color.warn).apply {
            setPadding(0, dp(8), 0, dp(4))
        })
        c.addView(muted(getString(R.string.mic_host_client_stays_on)).apply {
            setPadding(0, dp(4), 0, dp(4))
        })
        callForwarding(c)
    }

    /**
     * Samsung's call-forwarding mode (issue #34), on Samsung phones only and off by default: a last resort for phones
     * where no Android way into the call opens. It writes Samsung audio keys that other phones never need, so it is the
     * owner's choice, never automatic.
     */
    private fun callForwarding(c: LinearLayout) {
        if (!Build.MANUFACTURER.equals("samsung", ignoreCase = true)) return
        row(c, null, Tone.NEUTRAL, getString(R.string.ui_callfwd_switch), getString(R.string.ui_callfwd_switch_sub),
            end = toggle(app.hub.audio.callFwdAllowed, getString(R.string.ui_callfwd_switch)) { on -> app.hub.audio.setCallFwdAllowed(on) })
    }

    /** Android's own radio button, in the accent; the row around it takes the tap. */
    private fun radio(on: Boolean) = RadioButton(this).apply {
        isChecked = on; isClickable = false; isFocusable = false
        buttonTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(col(R.color.accent), col(R.color.muted)))
    }
}

package app.tether.screens

import android.app.AlertDialog
import android.app.NotificationManager
import android.app.role.RoleManager
import android.content.ClipboardManager
import android.content.Intent
import android.provider.Settings
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.RadioButton
import app.tether.R
import app.tether.adb.Adb
import app.tether.helper.MicPath
import app.tether.link.Hub
import app.tether.screens.PhoneFixture.app
import app.tether.screens.Screens.alert
import app.tether.screens.Screens.dialogTexts
import app.tether.screens.Screens.has
import app.tether.screens.Screens.started
import app.tether.screens.Screens.tap
import app.tether.screens.Screens.texts
import app.tether.ui.DialerActivity
import app.tether.ui.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController

/** The phone app's main screen: link and pairing, the setup steps, call audio settings and Help, tap by tap. */
@RunWith(ScreenRunner::class)
class PhoneMainScreenTest {
    private fun s(id: Int, vararg args: Any) = app.getString(id, *args)
    private lateinit var c: ActivityController<MainActivity>
    private val a get() = c.get()

    @Before fun setUp() {
        Screens.fresh()
        c = PhoneFixture.open(MainActivity::class.java)
        Screens.clearStarted()
    }

    /** A setup step's own button (in the step's row, beside its title). */
    private fun stepButton(title: String): android.view.View {
        val t = Screens.all(Screens.root(a)).filterIsInstance<android.widget.TextView>().singleOrNull { it.isShown && it.text.toString() == title }
            ?: throw AssertionError("no step \"$title\": ${texts(a)}")
        return Screens.all(t.parent.parent as android.view.ViewGroup).filterIsInstance<android.widget.Button>().single()
    }

    private fun upper(id: Int) = s(id).uppercase(app.resources.configuration.locales[0])

    @Test fun showsEverySection() {
        assertTrue(texts(a).toString(), has(a, s(R.string.app_name)))
        for (t in listOf(R.string.section_link, R.string.section_setup, R.string.section_audio, R.string.section_help))
            assertTrue("${s(t)}: ${texts(a)}", has(a, upper(t)))
        assertTrue("not paired yet: ${texts(a)}", has(a, s(R.string.state_unpaired)))
    }

    @Test fun theKeypadButtonOpensTheDialer() {
        tap(a, s(R.string.main_phone))
        assertEquals(DialerActivity::class.java.name, started()?.component?.className)
    }

    @Test fun setupListsTheStepsWithWhatToDo() {
        for (step in listOf(R.string.step_permissions, R.string.step_dialer, R.string.step_battery, R.string.step_adb))
            assertTrue("${s(step)}: ${texts(a)}", texts(a).any { it.contains(s(step)) })
        assertTrue("help for a missing step: ${texts(a)}", has(a, s(R.string.help_permissions)))
        assertTrue(texts(a).toString(), has(a, s(R.string.step_adb_tcp)))
    }

    @Test fun grantAsksForThePermissions() {
        tap(a, s(R.string.action_grant))
        val asked = shadowOf(a).lastRequestedPermission
        assertNotNull(asked)
        assertTrue(asked!!.requestedPermissions.contains(android.Manifest.permission.READ_SMS))
    }

    @Test fun theDialerStepAsksForTheRoleAndSaysWhenItWasNotGiven() {
        shadowOf(app.getSystemService(RoleManager::class.java)).addAvailableRole(RoleManager.ROLE_DIALER)
        tap(stepButton(s(R.string.step_n, 2, s(R.string.step_dialer))))
        val asked = shadowOf(a).nextStartedActivityForResult
        assertNotNull("the role request opens", asked)
        shadowOf(a).receiveResult(asked.intent, android.app.Activity.RESULT_CANCELED, null)
        Screens.idle()
        assertTrue(texts(a).toString(), has(a, s(R.string.dialer_role_not_granted)))
    }

    @Test fun withoutTheRoleOnThisPhoneItSaysSo() {
        tap(stepButton(s(R.string.step_n, 2, s(R.string.step_dialer))))
        assertTrue(texts(a).toString(), has(a, s(R.string.dialer_role_unavailable)))
    }

    @Test fun theBatteryStepOpensAndroidsPage() {
        tap(stepButton(s(R.string.step_n, 3, s(R.string.step_battery))))
        assertEquals(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, started()?.action)
    }

    @Test fun wirelessDebuggingPairingPostsTheCodeNotificationAndOpensDeveloperOptions() {
        tap(stepButton(s(R.string.step_n, 4, s(R.string.step_adb))))
        val n = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications
        assertTrue("the pairing-code notification: $n", n.any { it.actions?.any { a -> a.remoteInputs?.isNotEmpty() == true } == true })
        assertEquals(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS, started()?.action)
    }

    @Test fun tcpDebuggingExplainsFirstAndCancelChangesNothing() {
        tap(stepButton(s(R.string.step_adb_tcp)))
        val d = alert()!!
        assertTrue(dialogTexts(d).toString(), dialogTexts(d).contains(s(R.string.adb_tcp_howto)))
        d.getButton(AlertDialog.BUTTON_NEGATIVE).performClick(); Screens.idle()
        assertFalse(app.prefs.getBoolean(Adb.PREF_LEGACY, false))
    }

    // ------------------------------------------------------------------ pairing

    @Test fun pairShowsTheCodeWithItsTimeAndTheOldAppForm() {
        tap(a, s(R.string.pair_iphone))
        assertTrue("a QR code", Screens.all(Screens.root(a)).filterIsInstance<ImageView>().any { it.isShown && it.drawable != null })
        assertTrue(texts(a).toString(), has(a, s(R.string.pair_hint)))
        assertTrue(texts(a).toString(), texts(a).any { it.startsWith(s(R.string.pair_expires, 299).substringBefore("299").trim()) })
        tap(a, s(R.string.pair_old_app))
        assertTrue(texts(a).toString(), has(a, s(R.string.pair_hint_old)) && has(a, s(R.string.pair_new_code)))
    }

    @Test fun aPairedClientIsListedAndCanBeUnpaired() {
        app.keys.addCentral(ByteArray(65) { 4 }, "Test iPhone")
        c.pause(); c.resume(); Screens.idle()
        assertTrue(texts(a).toString(), texts(a).any { it.contains("Test iPhone") })
        tap(a, s(R.string.unpair))
        val d = alert()!!
        assertTrue(dialogTexts(d).contains(s(R.string.unpair_confirm_named, "Test iPhone")))
        d.getButton(AlertDialog.BUTTON_POSITIVE).performClick(); Screens.idle()
        assertFalse(app.keys.isPaired)
        assertFalse(texts(a).toString(), texts(a).any { it.contains("Test iPhone") })
    }

    // ------------------------------------------------------------------ call audio settings

    @Test fun theMicSettingIsChosenHere() {
        val radios = Screens.all(Screens.root(a)).filterIsInstance<RadioButton>()
        assertEquals(listOf(s(R.string.mic_choice_auto), s(R.string.mic_choice_mute), s(R.string.mic_choice_open)), radios.map { it.text.toString() })
        assertTrue("the default is auto", radios[0].isChecked)
        radios[1].performClick()
        Screens.settle { app.hub.audio.mic == MicPath.Setting.MUTE }
        assertEquals(MicPath.Setting.MUTE, app.hub.audio.mic)
    }

    @Test fun theCallScreenWhileBridgedCanBeTurnedOff() {
        val box = Screens.all(Screens.root(a)).filterIsInstance<CheckBox>().single { it.text == s(R.string.call_screen_bridged) }
        assertTrue(box.isChecked)
        box.performClick()
        assertFalse(app.prefs.getBoolean(Hub.PREF_CALL_SCREEN, true))
    }

    @Test fun theLinkLogShowsSharesAndCopies() {
        tap(a, s(R.string.link_log))
        var d = alert()!!
        assertTrue("a header names the app: ${dialogTexts(d)}", dialogTexts(d).any { it.startsWith("Tether ") })
        d.getButton(AlertDialog.BUTTON_NEUTRAL).performClick(); Screens.idle()
        assertTrue(app.getSystemService(ClipboardManager::class.java).primaryClip!!.getItemAt(0).text.startsWith("Tether "))
        tap(a, s(R.string.link_log))
        d = alert()!!
        d.getButton(AlertDialog.BUTTON_POSITIVE).performClick(); Screens.idle()
        assertEquals(Intent.ACTION_CHOOSER, started()?.action)
    }

    @Test fun theSelfTestAndHelperButtonsAreThere() {
        assertTrue(texts(a).toString(), has(a, s(R.string.action_selftest)) && texts(a).any { it.contains(s(R.string.step_helper)) })
    }

    // ------------------------------------------------------------------ Help

    private fun report(): AlertDialog {
        tap(a, s(R.string.report_title))
        Screens.settle(15_000) { alert()?.let { dialogTexts(it).contains(s(R.string.action_close)) } == true }
        return alert() ?: throw AssertionError("no report dialog")
    }

    @Test fun theProblemReportIsBuiltSharedAndCopied() {
        val d = report()
        assertTrue(dialogTexts(d).toString(), dialogTexts(d).any { it.startsWith(s(R.string.report_ready, 0).substringBefore("(")) })
        d.getButton(AlertDialog.BUTTON_POSITIVE).performClick(); Screens.idle()
        val chooser = started()
        assertEquals(Intent.ACTION_CHOOSER, chooser?.action)
        @Suppress("DEPRECATION") val send = chooser!!.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        @Suppress("DEPRECATION") assertNotNull("as a file", send.getParcelableExtra<android.net.Uri>(Intent.EXTRA_STREAM))
        report().getButton(AlertDialog.BUTTON_NEUTRAL).performClick(); Screens.idle()
        assertTrue(app.getSystemService(ClipboardManager::class.java).primaryClip!!.getItemAt(0).text.isNotEmpty())
    }

    @Test fun checkForUpdatesSaysWhenGitHubCannotBeReached() {
        tap(a, s(R.string.update_check))
        Screens.settle(10_000) { has(a, s(R.string.update_err_network)) }
        assertTrue(texts(a).toString(), has(a, s(R.string.update_err_network)))
        assertTrue("it can be tried again", has(a, s(R.string.update_check)))
    }

    @Test fun theDailyUpdateCheckTurnsOnAndOff() {
        tap(a, s(R.string.update_daily_on))
        assertTrue(texts(a).toString(), has(a, s(R.string.update_daily_off)))
        tap(a, s(R.string.update_daily_off))
        assertTrue(texts(a).toString(), has(a, s(R.string.update_daily_on)))
    }
}

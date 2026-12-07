package app.tether.ui

import android.graphics.Typeface
import android.text.InputType
import android.widget.EditText
import android.widget.Toast
import app.tether.R

/** Small SMS composer required by Android's default-SMS role; everyday message management stays on the paired client. */
class SmsComposeActivity : Screen() {
    private lateinit var recipient: EditText
    private lateinit var message: EditText

    override fun build() {
        topBar(getString(R.string.sms_compose_title), true)
        val box = card()
        header(box, getString(R.string.sms_compose_recipient))
        recipient = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_PHONE
            setSingleLine()
            setTextColor(col(R.color.text))
            setHintTextColor(col(R.color.muted))
            typeface = app.uiTypeface
            setText(intent.data?.schemeSpecificPart?.substringBefore('?').orEmpty())
            hint = getString(R.string.sms_compose_recipient)
        }
        box.addView(recipient, LinearLayoutParams())
        header(box, getString(R.string.sms_compose_message))
        message = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 4
            gravity = android.view.Gravity.TOP
            setTextColor(col(R.color.text))
            setHintTextColor(col(R.color.muted))
            typeface = app.uiTypeface
            hint = getString(R.string.sms_compose_message)
            setText(intent.getStringExtra("sms_body") ?: intent.data?.getQueryParameter("body").orEmpty())
        }
        box.addView(message, LinearLayoutParams())
        primary(getString(R.string.sms_compose_send)) {
            val to = recipient.text.toString().trim()
            val body = message.text.toString()
            val error = app.sms.send(to, body, null, System.nanoTime().toInt())
            if (error == null) finish()
            else Toast.makeText(this, getString(R.string.sms_compose_failed, error), Toast.LENGTH_LONG).show()
        }
        secondary(getString(R.string.sms_compose_cancel)) { finish() }
    }

    private fun LinearLayoutParams() = android.widget.LinearLayout.LayoutParams(-1, -2).apply {
        bottomMargin = dp(10)
    }
}

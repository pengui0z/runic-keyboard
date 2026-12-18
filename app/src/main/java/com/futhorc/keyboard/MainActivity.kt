package com.futhorc.keyboard

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.util.Log
import android.view.Gravity
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kotlin.math.roundToInt

/**
 * Onboarding. Android requires the user to enable and select an IME by hand.
 * The app cannot do either step itself, so the public build explains the trip
 * to Settings, leaves a way back, and checks automatically when we return.
 */
class MainActivity : Activity() {

    private lateinit var status: TextView

    private var wasEnabled = false
    private var introShown = false
    private var pendingAfterPermission: (() -> Unit)? = null

    private val dp: (Int) -> Int
        get() = { (it * resources.displayMetrics.density).roundToInt() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            buildUi()
        } catch (t: Throwable) {
            showCrash(t)
        }
    }

    private fun buildUi() {
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(30), dp(22), dp(36))
        }

        column.addView(TextView(this).apply {
            text = "ᚠᚢᚦᚩᚱᚳ"
            typeface = Fonts.runic(this@MainActivity)
            textSize = 40f
            gravity = Gravity.CENTER_HORIZONTAL
        })

        column.addView(TextView(this).apply {
            text = getString(R.string.app_name)
            textSize = 22f
            gravity = Gravity.CENTER_HORIZONTAL
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dp(4), 0, dp(2))
        })

        status = TextView(this).apply {
            textSize = 15f
            setPadding(dp(14), dp(12), dp(14), dp(12))
            setBackgroundColor(0x1A000000)
        }
        column.addView(status)

        if (BuildConfig.PUBLIC_BUILD) publicContent(column) else developerContent(column)

        setContentView(ScrollView(this).apply { addView(column) })
        wasEnabled = imeState().first
    }

    /** Public build: instructions only, with a guided hand back from Settings. */
    private fun publicContent(column: LinearLayout) {
        column.addView(body("""
            This app is a keyboard, not a normal app. Android will leave this
            screen for Settings — that is normal and required. Switch the
            keyboard ON there, then press Back. A notification can bring you
            back if you lose this screen, and this app will notice the change
            automatically.
        """.trimIndent(), top = 20))

        column.addView(sectionLabel("Activate in 3 steps"))
        column.addView(body("""
            1 · Tap "Turn it ON in Settings".
            2 · Switch on "Runic Keyboard", then press Back.
            3 · Tap "Choose Runic Keyboard" and select it. On many phones you
                 must long-press the keyboard icon to see the list.
        """.trimIndent()))

        column.addView(button("1 · Turn it ON in Settings") { openImeSettingsWithGuide() })
        column.addView(button("2 · Choose Runic Keyboard") { chooseKeyboardWithGuide() })
        column.addView(button("Theme manager") { openThemeManager() })

        column.addView(sectionLabel("If it is not listed"))
        column.addView(body("""
            Samsung: Settings → General management → Keyboard list and default
            → Runic Keyboard → On, then set it as Default.

            Other Android: Settings → System → Languages & input → On-screen
            keyboard → Manage keyboards → Runic Keyboard → On.
        """.trimIndent()))

        column.addView(sectionLabel("Privacy"))
        column.addView(body("""
            No network permission, no tracking. Your board choice, recent emoji,
            autocorrect exceptions and theme stay on this device only and start
            empty. The theme manager can add your own image or video wallpaper;
            nothing personal is bundled. Rune keys sit where QWERTY puts them,
            so type by the
            sound of the letter. Use the strip above the keys for Latin, emoji,
            transliteration and the keyboard switcher.
        """.trimIndent()))
    }

    /** Developer build: the old onboarding, scratchpad and test field. */
    private fun developerContent(column: LinearLayout) {
        column.addView(TextView(this).apply {
            text = "Anglo-Saxon futhorc · ᚪᚫᚣᛠᛡᛢᛣᛤᛥ"
            typeface = Fonts.runic(this@MainActivity)
            textSize = 14f
            alpha = 0.65f
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, 0, 0, dp(22))
        })

        column.addView(button("1 · Enable the keyboard") { openImeSettingsWithGuide() })
        column.addView(button("2 · Choose Runic Keyboard") { chooseKeyboardWithGuide() })
        column.addView(button("3 · Open the rune pad") { openRunePad() })
        column.addView(button("Theme manager") { openThemeManager() })

        column.addView(sectionLabel("Try it here"))
        column.addView(EditText(this).apply {
            hint = "Tap here and type…"
            typeface = Fonts.runic(this@MainActivity)
            textSize = 24f
            minLines = 3
            gravity = Gravity.TOP
            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setPadding(dp(12), dp(10), dp(12), dp(10))
        })

        column.addView(sectionLabel("How the board works"))
        column.addView(body("""
            The letter keys sit where QWERTY puts them and each one holds the
            rune for that key's sound: W is ᚹ, R is ᚱ, T is ᛏ, A is ᚪ. The
            Latin equivalent is printed under every rune.

            The top row is for sounds no single letter covers: ᚦ th, ᛇ eo,
            ᛠ ea, ᛡ io, ᛝ ng, ᚫ ae, ᛟ oe, plus ᛥ st, ᛲ sh and the word
            separator ᛫.

            ⇧ swaps in the alternate forms where one exists — long-branch and
            short-twig pairs, the dotted variants — and long-pressing a rune
            types its alternate without leaving the layer.

            The strip above the keys holds the switches: "latin" / "runes"
            flips between this board and a normal Latin board, "translit"
            (Latin board only) turns typing into transliteration — type
            "thild" and get ᚦᛁᛚᛞ, "ea" and get ᛠ — "emoji" opens the emoji
            board, and "keyboard ▾" opens the system keyboard switcher. The
            small ⚙ opens the theme manager. The strip also shows the current
            layer, and the board you pick is
            remembered next time the keyboard opens.

            The emoji board has nine categories — faces, people, nature, food,
            travel, fun, objects, symbols, flags — with a tab row beneath the
            emoji to switch page.

            On the Latin board the strip turns into suggestions while you type
            a word: tap one to finish the word and add a space. It is British
            English, so "colour", "organise" and "centre" are right and the
            American spellings are corrected. Space or enter fixes common
            slips ("teh", "recieve", "dont"); the ▾ at the right of the strip
            puts the switches back without typing anything.

            Long-press space for the runic word separator ᛫.
        """.trimIndent()))

        column.addView(sectionLabel("A note on fonts"))
        column.addView(body("""
            Runes live in Unicode at U+16A0–U+16F8, so the keyboard commits real
            text that you can copy, search and paste anywhere. Whether another
            app can draw them depends on that app's font: most current Android
            builds include runic coverage, some don't and will show boxes.
            This app bundles its own rune font, so the keys and the rune pad
            always look right.
        """.trimIndent()))
    }

    override fun onResume() {
        try {
            super.onResume()
            refreshStatus()

            if (BuildConfig.PUBLIC_BUILD && !introShown) {
                introShown = true
                val (enabled, current) = imeState()
                when {
                    !enabled -> showWelcomeDialog()
                    !current -> showChooseHintDialog()
                }
            }
        } catch (t: Throwable) {
            showCrash(t)
        }
    }

    private fun imeState(): Pair<Boolean, Boolean> = runCatching {
        val enabled = Settings.Secure.getString(
            contentResolver, Settings.Secure.ENABLED_INPUT_METHODS
        ).orEmpty()
        val current = Settings.Secure.getString(
            contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD
        ).orEmpty()
        enabled.split(':').any { it.startsWith("$packageName/") } to
            current.startsWith("$packageName/")
    }.getOrDefault(false to false)

    private fun refreshStatus() {
        val (isEnabled, isCurrent) = imeState()
        status.text = when {
            isCurrent -> "✓ Active. You can type with Runic Keyboard now."
            isEnabled -> "✓ ON. Now tap \"Choose Runic Keyboard\" below."
            else -> "Not ON yet. Start with step 1."
        }
        val justEnabled = isEnabled && !wasEnabled
        wasEnabled = isEnabled
        if (justEnabled && BuildConfig.PUBLIC_BUILD && !isFinishing) {
            showChooseHintDialog()
        }
    }

    // ---- guided activation ---------------------------------------------

    private fun openImeSettingsWithGuide() {
        requestNotificationPermissionThen {
            showReturnNotification()
            openImeSettingsInternal()
        }
    }

    private fun chooseKeyboardWithGuide() {
        val (isEnabled, isCurrent) = imeState()
        if (!isEnabled) {
            showNeedEnableDialog()
            return
        }
        if (isCurrent) {
            Toast.makeText(this, "Runic Keyboard is already active.", Toast.LENGTH_SHORT).show()
            return
        }
        requestNotificationPermissionThen {
            showReturnNotification()
            pickKeyboard()
        }
    }

    private fun openImeSettingsInternal() {
        val intents = listOf(
            Intent(Settings.ACTION_INPUT_METHOD_SETTINGS) to false,
            Intent(Settings.ACTION_SETTINGS) to true,
        )
        for ((intent, isFallback) in intents) {
            try {
                startActivity(intent)
                if (isFallback) {
                    Toast.makeText(
                        this,
                        "Find Languages & input → On-screen keyboard → Manage keyboards",
                        Toast.LENGTH_LONG,
                    ).show()
                }
                return
            } catch (_: ActivityNotFoundException) {
                // Try the next one.
            }
        }
    }

    private fun pickKeyboard() {
        val imm = getSystemService(InputMethodManager::class.java)
        imm?.showInputMethodPicker()
    }

    private fun showWelcomeDialog() {
        dialog(
            title = "How activation works",
            message = """
                Android does not let a keyboard turn itself on from inside an app.
                Tap Open settings, switch Runic Keyboard ON, then press Back to
                return here. If this screen disappears, use the setup
                notification or open the app again — it will notice automatically.
            """.trimIndent(),
            positive = "Open settings" to { openImeSettingsWithGuide() },
            negative = "Got it" to null,
        )
    }

    private fun showNeedEnableDialog() {
        dialog(
            title = "Turn it ON first",
            message = """
                Runic Keyboard is not enabled yet, so Android will not offer it
                in the keyboard list. Tap Open settings, switch it ON, press
                Back, then tap Choose Runic Keyboard here.
            """.trimIndent(),
            positive = "Open settings" to { openImeSettingsWithGuide() },
            negative = "Close" to null,
        )
    }

    private fun showChooseHintDialog() {
        dialog(
            title = "One more step",
            message = """
                Runic Keyboard is ON. Tap Choose Runic Keyboard, then select it
                in the list. If the list appears as a keyboard icon while you
                type, long-press that icon to see all keyboards.
            """.trimIndent(),
            positive = "Choose now" to { chooseKeyboardWithGuide() },
            negative = "Later" to null,
        )
    }

    private fun dialog(
        title: String,
        message: String,
        positive: Pair<String, (() -> Unit)?>,
        negative: Pair<String, (() -> Unit)?>,
    ) {
        if (isFinishing) return
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton(positive.first) { _, _ -> positive.second?.invoke() }
            .setNegativeButton(negative.first) { _, _ -> negative.second?.invoke() }
            .show()
    }

    // ---- return notification -------------------------------------------

    private fun requestNotificationPermissionThen(action: () -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        ) {
            action()
            return
        }
        pendingAfterPermission = action
        requestPermissions(
            arrayOf(Manifest.permission.POST_NOTIFICATIONS),
            NOTIFICATION_PERMISSION_REQUEST,
        )
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == NOTIFICATION_PERMISSION_REQUEST) {
            val action = pendingAfterPermission
            pendingAfterPermission = null
            action?.invoke()
        }
    }

    private fun showReturnNotification() {
        if (!BuildConfig.PUBLIC_BUILD) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return

        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(
                    SETUP_CHANNEL_ID,
                    "Keyboard setup",
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply { description = "Return to Runic Keyboard activation steps" },
            )
        }

        val back = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pending = PendingIntent.getActivity(
            this,
            SETUP_NOTIFICATION_ID,
            back,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(this, SETUP_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Runic Keyboard setup")
            .setContentText("Tap to return to the activation steps")
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        manager.notify(SETUP_NOTIFICATION_ID, notification)
    }

    private fun openThemeManager() {
        startActivity(Intent(this, ThemeActivity::class.java))
    }

    /** Reflection keeps RunePadActivity out of the public variant's dex. */
    private fun openRunePad() {
        try {
            val clazz = Class.forName("com.futhorc.keyboard.RunePadActivity")
            startActivity(Intent(this, clazz))
        } catch (_: Throwable) {
            // Not present in the public build.
        }
    }

    /** If startup ever throws, show the reason instead of silently closing. */
    private fun showCrash(t: Throwable) {
        val trace = Log.getStackTraceString(t)
        val details = "Runic Keyboard hit an error:\n\n$trace"
        val copy = Button(this).apply {
            text = "Copy error details"
            textSize = 15f
            isAllCaps = false
            setOnClickListener {
                val manager = getSystemService(ClipboardManager::class.java)
                manager?.setPrimaryClip(ClipData.newPlainText("Runic Keyboard crash", details))
                Toast.makeText(this@MainActivity, "Error details copied", Toast.LENGTH_SHORT).show()
            }
        }
        val text = TextView(this).apply {
            this.text = details
            textSize = 11f
            setTextIsSelectable(true)
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(copy)
            addView(text)
        }
        setContentView(ScrollView(this).apply { addView(box) })
    }

    // ---- tiny UI helpers ----------------------------------------------

    private fun button(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        textSize = 16f
        isAllCaps = false
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(10) }
    }

    private fun sectionLabel(label: String) = TextView(this).apply {
        text = label
        textSize = 13f
        alpha = 0.6f
        isAllCaps = true
        letterSpacing = 0.08f
        setPadding(0, dp(26), 0, dp(8))
    }

    private fun body(label: String, top: Int = 0) = TextView(this).apply {
        text = label
        textSize = 15f
        alpha = 0.85f
        setLineSpacing(dp(4).toFloat(), 1f)
        setPadding(0, dp(top), 0, 0)
    }

    private companion object {
        const val NOTIFICATION_PERMISSION_REQUEST = 42
        const val SETUP_CHANNEL_ID = "runic_keyboard_setup"
        const val SETUP_NOTIFICATION_ID = 91
    }
}

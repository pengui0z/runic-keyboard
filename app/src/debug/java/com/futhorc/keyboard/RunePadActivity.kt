package com.futhorc.keyboard

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kotlin.math.roundToInt

/**
 * A scratchpad in the bundled rune font, plus the full futhorc as a tap-to-
 * insert cheat sheet. Useful when an app can't draw runes: write here, then
 * copy or share the text.
 */
class RunePadActivity : Activity() {

    private lateinit var pad: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad4 = { v: Int -> (v * resources.displayMetrics.density).roundToInt() }
        val runic = Fonts.runic(this)

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad4(18), pad4(22), pad4(18), pad4(28))
        }

        column.addView(TextView(this).apply {
            text = "Rune Pad"
            textSize = 22f
            setTypeface(typeface, Typeface.BOLD)
        })

        column.addView(TextView(this).apply {
            text = "Written in the bundled font, so it renders even where the system font has no runes."
            textSize = 13f
            alpha = 0.65f
            setPadding(0, pad4(4), 0, pad4(14))
        })

        pad = EditText(this).apply {
            typeface = runic
            textSize = 26f
            minLines = 4
            gravity = Gravity.TOP
            hint = "ᚻᚫᛚ ᛋᛁᚦᚪᚾ"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            setPadding(pad4(12), pad4(10), pad4(12), pad4(10))
        }
        column.addView(pad)

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, pad4(10), 0, 0)
        }
        actions.addView(smallButton("Copy") { copyPad() })
        actions.addView(smallButton("Share") { sharePad() })
        actions.addView(smallButton("Clear") { pad.setText("") })
        column.addView(actions)

        column.addView(TextView(this).apply {
            text = "FUTHORC · THREE ÆTTIR"
            textSize = 13f
            alpha = 0.6f
            letterSpacing = 0.08f
            setPadding(0, pad4(28), 0, pad4(10))
        })

        Layouts.alphabet.chunked(3).forEach { row ->
            val rowView = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            row.forEach { rune ->
                rowView.addView(runeCell(rune, runic, pad4), weight(1f))
            }
            repeat(3 - row.size) {
                rowView.addView(View(this), weight(1f))
            }
            column.addView(rowView)
        }

        setContentView(ScrollView(this).apply { addView(column) })
    }

    private fun runeCell(rune: Rune, runic: Typeface, pad4: (Int) -> Int) =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, pad4(8), 0, pad4(8))
            isClickable = true
            isFocusable = true
            setOnClickListener { insert(rune.glyph) }

            addView(TextView(this@RunePadActivity).apply {
                text = rune.glyph
                typeface = runic
                textSize = 28f
                gravity = Gravity.CENTER
                width = pad4(40)
            })
            addView(TextView(this@RunePadActivity).apply {
                text = if (rune.variant != null) "${rune.name} · ${rune.latin}" else rune.name
                textSize = 11f
                alpha = 0.7f
            })
        }

    private fun insert(text: String) {
        val start = pad.selectionStart.coerceAtLeast(0)
        pad.text.insert(start, text)
    }

    private fun copyPad() {
        val clipboard = getSystemService(ClipboardManager::class.java) ?: return
        clipboard.setPrimaryClip(ClipData.newPlainText("Futhorc", pad.text.toString()))
        Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
    }

    private fun sharePad() {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, pad.text.toString())
        }
        startActivity(Intent.createChooser(intent, "Share runes"))
    }

    private fun smallButton(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        textSize = 14f
        isAllCaps = false
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
    }

    private fun weight(value: Float) = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, value)
}

package ru.proektor.mediahub.ui

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import ru.proektor.mediahub.R

class ConfirmDialog(
    context: Context,
    private val title: String,
    private val message: String,
    private val confirmLabel: String,
    private val focusCancel: Boolean = false,
    private val onConfirm: () -> Unit
) : Dialog(context, R.style.Theme_MediaHub_Dialog) {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.dialog_confirm)
        window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        window?.let { dialogWindow ->
            WindowCompat.setDecorFitsSystemWindows(dialogWindow, false)
            WindowInsetsControllerCompat(dialogWindow, dialogWindow.decorView).apply {
                hide(WindowInsetsCompat.Type.systemBars())
                systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        }
        setCanceledOnTouchOutside(false)

        val root = findViewById<View>(R.id.confirmRoot)
        val panel = findViewById<View>(R.id.confirmPanel)
        root.setOnClickListener { dismiss() }
        panel.setOnClickListener { }

        findViewById<TextView>(R.id.confirmTitle).text = title
        findViewById<TextView>(R.id.confirmMessage).text = message
        val cancel = findViewById<Button>(R.id.confirmCancel)
        cancel.setOnClickListener { dismiss() }

        val confirm = findViewById<Button>(R.id.confirmOk)
        confirm.text = confirmLabel
        confirm.setOnClickListener {
            dismiss()
            onConfirm()
        }
        if (focusCancel) cancel.requestFocus() else confirm.requestFocus()
    }
}

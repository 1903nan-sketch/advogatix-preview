package com.lista.launcher

import android.app.Activity
import android.app.Dialog
import android.graphics.drawable.Drawable
import android.os.Build
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

/** Painel que sobe da parte de baixo da tela, no lugar das caixas de diálogo padrão. */
class Sheet(private val activity: Activity) {

    class Item(
        val label: CharSequence,
        val detail: CharSequence? = null,
        val group: Int = 0,
        val danger: Boolean = false,
        /** Mantém o painel aberto (ex.: liga/desliga) e permite atualizar o texto à direita. */
        val keepOpen: Boolean = false,
        val icon: Drawable? = null,
        val action: (detail: TextView) -> Unit,
    )

    fun show(title: CharSequence?, items: List<Item>, message: CharSequence? = null): Dialog {
        val dialog = Dialog(activity, R.style.ListaSheet)
        val inflater = LayoutInflater.from(dialog.context)
        val root = inflater.inflate(R.layout.sheet, null)
        setTitle(root, title)
        if (!message.isNullOrBlank()) {
            root.findViewById<TextView>(R.id.sheetMessage).apply {
                text = message
                visibility = View.VISIBLE
            }
        }
        val list = root.findViewById<LinearLayout>(R.id.sheetItems)
        var lastGroup = items.firstOrNull()?.group
        for (item in items) {
            if (item.group != lastGroup) {
                list.addView(divider())
                lastGroup = item.group
            }
            val row = inflater.inflate(R.layout.sheet_item, list, false)
            val label = row.findViewById<TextView>(R.id.label)
            val detail = row.findViewById<TextView>(R.id.detail)
            label.text = item.label
            if (item.icon != null) {
                label.setCompoundDrawablesRelative(item.icon, null, null, null)
                label.compoundDrawablePadding = (16 * activity.resources.displayMetrics.density).toInt()
            }
            if (item.danger) label.setTextColor(activity.getColor(R.color.danger))
            if (item.detail != null) {
                detail.text = item.detail
                detail.visibility = View.VISIBLE
            }
            row.setOnClickListener {
                if (!item.keepOpen) dialog.dismiss()
                item.action(detail)
            }
            list.addView(row)
        }
        present(dialog, root, keyboard = false)
        return dialog
    }

    fun showInput(
        title: CharSequence,
        initial: String,
        primary: CharSequence,
        secondary: CharSequence?,
        onPrimary: (String) -> Unit,
        onSecondary: (() -> Unit)?,
    ): Dialog {
        val dialog = Dialog(activity, R.style.ListaSheet)
        val root = LayoutInflater.from(dialog.context).inflate(R.layout.sheet_input, null)
        setTitle(root, title)
        val input = root.findViewById<EditText>(R.id.input)
        val primaryView = root.findViewById<TextView>(R.id.primary)
        val secondaryView = root.findViewById<TextView>(R.id.secondary)
        input.setText(initial)
        input.setSelection(initial.length)
        primaryView.text = primary
        val submit = {
            dialog.dismiss()
            onPrimary(input.text.toString())
        }
        primaryView.setOnClickListener { submit() }
        input.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                submit(); true
            } else {
                false
            }
        }
        if (secondary != null && onSecondary != null) {
            secondaryView.text = secondary
            secondaryView.setOnClickListener {
                dialog.dismiss()
                onSecondary()
            }
        } else {
            secondaryView.visibility = View.GONE
        }
        present(dialog, root, keyboard = true)
        input.requestFocus()
        return dialog
    }

    private fun setTitle(root: View, title: CharSequence?) {
        val titleView = root.findViewById<TextView>(R.id.sheetTitle)
        if (title.isNullOrBlank()) titleView.visibility = View.GONE else titleView.text = title
    }

    private fun divider() = View(activity).apply {
        setBackgroundColor(activity.getColor(R.color.divider))
        val dp = resources.displayMetrics.density
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (1 * dp).toInt().coerceAtLeast(1)).apply {
            setMargins((28 * dp).toInt(), (6 * dp).toInt(), (28 * dp).toInt(), (6 * dp).toInt())
        }
    }

    private fun present(dialog: Dialog, root: View, keyboard: Boolean) {
        // Liquid Glass: o painel é de vidro e o que fica atrás dele é desfocado (Android 12+).
        val blur = Glass.blurAvailable(activity)
        root.background = GlassDrawable(
            activity,
            radiusDp = 28f,
            tint = if (blur) GlassDrawable.PANEL_TINT_BLUR else GlassDrawable.PANEL_TINT_SOLID,
            topCornersOnly = true,
        )
        root.findViewById<View>(R.id.input)?.background = GlassDrawable(activity, 26f, 0x14FFFFFF, shine = 0.7f)
        dialog.setContentView(root)
        dialog.window?.apply {
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            setGravity(Gravity.BOTTOM)
            if (blur && Build.VERSION.SDK_INT >= 31) {
                addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                attributes = attributes.apply {
                    blurBehindRadius = (BLUR_BEHIND_DP * activity.resources.displayMetrics.density).toInt()
                    dimAmount = 0.3f
                }
                navigationBarColor = GlassDrawable.PANEL_TINT_BLUR
            }
            setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                    if (keyboard) WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE else 0,
            )
        }
        // Em telas "de ponta a ponta" (Android 15+), o painel passa por baixo da barra de
        // navegação: completa o espaço embaixo para o conteúdo não ficar escondido.
        val basePadding = root.paddingBottom
        root.setOnApplyWindowInsetsListener { v, insets ->
            @Suppress("DEPRECATION")
            val bottom = if (Build.VERSION.SDK_INT >= 30) {
                insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime()).bottom
            } else {
                insets.systemWindowInsetBottom
            }
            v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight, basePadding + bottom)
            insets
        }
        dialog.show()
    }

    private companion object {
        const val BLUR_BEHIND_DP = 18
    }
}

/** Lista do painel: rola quando passa de 70% da altura da tela (ex.: escolher widget). */
class MaxHeightScrollView @JvmOverloads constructor(context: android.content.Context, attrs: android.util.AttributeSet? = null) :
    android.widget.ScrollView(context, attrs) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val max = (resources.displayMetrics.heightPixels * 0.7f).toInt()
        val size = View.MeasureSpec.getSize(heightMeasureSpec)
        val limit = if (View.MeasureSpec.getMode(heightMeasureSpec) == View.MeasureSpec.UNSPECIFIED) max else minOf(size, max)
        super.onMeasure(widthMeasureSpec, View.MeasureSpec.makeMeasureSpec(limit, View.MeasureSpec.AT_MOST))
    }
}

package com.lista.launcher

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * Biblioteca de Apps no estilo do iPhone: caixas por categoria, duas por linha.
 * Cada caixa mostra até 4 ícones; se a categoria tem mais de 4 apps, o quarto canto
 * vira um bloquinho com 4 ícones pequenos que abre a categoria inteira.
 */
class LibraryView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    ScrollView(context, attrs) {

    class Group(val title: String, val apps: List<AppEntry>)

    var iconFor: (AppEntry, Int) -> Drawable? = { _, _ -> null }
    var onLaunch: (AppEntry, View) -> Unit = { _, _ -> }
    var onAppLongPress: (AppEntry) -> Unit = {}
    var onOpenFolder: (Group) -> Unit = {}

    private val content = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private var groups: List<Group> = emptyList()
    private val density = resources.displayMetrics.density

    init {
        isVerticalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_IF_CONTENT_SCROLLS
        clipToPadding = false
        addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    fun setGroups(list: List<Group>) {
        groups = list
        render()
    }

    /** Redesenha com os ícones atuais (ex.: depois que os ícones terminam de carregar). */
    fun refresh() = render()

    private fun dp(v: Float) = v * density

    private fun render() {
        content.removeAllViews()
        val side = dp(22f)
        val gap = dp(22f)
        val total = if (width > 0) width else resources.displayMetrics.widthPixels
        val box = ((total - 2 * side - gap) / 2f).toInt()
        content.setPadding(side.toInt(), dp(12f).toInt(), side.toInt(), dp(40f).toInt())
        var row: LinearLayout? = null
        groups.forEachIndexed { i, group ->
            if (i % 2 == 0) {
                row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
                content.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            }
            val lp = LinearLayout.LayoutParams(box, LinearLayout.LayoutParams.WRAP_CONTENT)
            if (i % 2 == 1) lp.marginStart = gap.toInt()
            row?.addView(buildGroup(group, box), lp)
        }
    }

    private fun buildGroup(group: Group, box: Int): View {
        val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val frame = FrameLayout(context).apply {
            background = GradientDrawable().apply {
                cornerRadius = box * 0.22f
                setColor(0x1FFFFFFF)
            }
        }
        column.addView(frame, LinearLayout.LayoutParams(box, box))

        val pad = box * 0.115f
        val gap = box * 0.09f
        val cell = ((box - 2 * pad - gap) / 2f).toInt()
        fun place(view: View, k: Int, size: Int = cell) {
            frame.addView(
                view,
                FrameLayout.LayoutParams(size, size).apply {
                    leftMargin = (pad + (k % 2) * (cell + gap)).toInt()
                    topMargin = (pad + (k / 2) * (cell + gap)).toInt()
                },
            )
        }

        val big = if (group.apps.size <= 4) group.apps else group.apps.take(3)
        big.forEachIndexed { k, app -> place(iconView(app, cell), k) }
        if (group.apps.size > 4) place(cluster(group, cell), 3)

        val label = TextView(context).apply {
            text = group.title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTextColor(context.getColor(R.color.text_secondary))
            typeface = context.resources.getFont(R.font.manrope_medium)
            gravity = Gravity.CENTER_HORIZONTAL
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
        }
        column.addView(
            label,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(8f).toInt()
                bottomMargin = dp(18f).toInt()
            },
        )
        return column
    }

    private fun iconView(app: AppEntry, size: Int) = ImageView(context).apply {
        setImageDrawable(iconFor(app, size))
        scaleType = ImageView.ScaleType.FIT_CENTER
        contentDescription = app.label
        setOnClickListener { onLaunch(app, it) }
        setOnLongClickListener { onAppLongPress(app); true }
        pressEffect(this)
    }

    /** Quarto canto da caixa: 4 ícones pequenos; tocar abre a categoria inteira. */
    private fun cluster(group: Group, cell: Int): View {
        val holder = FrameLayout(context).apply {
            tag = "cluster:${group.title}"
            contentDescription = group.title
            setOnClickListener { onOpenFolder(group) }
        }
        val g = cell * 0.14f
        val mini = ((cell - g) / 2f).toInt()
        group.apps.drop(3).take(4).forEachIndexed { k, app ->
            val icon = ImageView(context).apply {
                setImageDrawable(iconFor(app, mini))
                scaleType = ImageView.ScaleType.FIT_CENTER
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            holder.addView(
                icon,
                FrameLayout.LayoutParams(mini, mini).apply {
                    leftMargin = ((k % 2) * (mini + g)).toInt()
                    topMargin = ((k / 2) * (mini + g)).toInt()
                },
            )
        }
        pressEffect(holder)
        return holder
    }

    /** Encolhe um pouco ao tocar, como no iPhone. Não consome o toque (o clique continua valendo). */
    @SuppressLint("ClickableViewAccessibility")
    private fun pressEffect(view: View) {
        view.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.9f).scaleY(0.9f).setDuration(90).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.animate().scaleX(1f).scaleY(1f).setDuration(140).start()
            }
            false
        }
    }
}

package com.dolphindash.game

import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.hypot

class TacticsScreen(private val activity: MainActivity) {
    private val ui = Ui(activity)
    private val prefs = activity.getSharedPreferences("tactics_lab", Context.MODE_PRIVATE)
    private val solved = prefs.getStringSet(SOLVED_DRILLS, emptySet()).orEmpty()
        .filterTo(mutableSetOf()) { savedId -> drills.any { it.id == savedId } }
    private val selectedMoves = mutableMapOf<String, Int>()
    private var activeDrill: Int? = null

    fun back(): Boolean {
        if (activeDrill == null) return false
        activeDrill = null
        activity.refreshScreen()
        return true
    }

    fun view(): View {
        val content = ui.column().apply { setPadding(ui.dp(16), ui.dp(11), ui.dp(16), ui.dp(15)) }
        val scroll = ScrollView(activity).apply {
            setBackgroundColor(Ui.BG)
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            addView(content, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }

        fun render() {
            content.removeAllViews()
            val index = activeDrill
            if (index == null) {
                renderList(content, onOpen = { drillIndex ->
                    activeDrill = drillIndex
                    render()
                }, onReset = { render() })
            } else {
                renderDrill(content, index, onList = {
                    activeDrill = null
                    render()
                }, onNext = {
                    activeDrill = (index + 1).takeIf { it < drills.size }
                    render()
                })
            }
            scroll.scrollTo(0, 0)
        }

        render()
        return scroll
    }

    private fun renderList(content: LinearLayout, onOpen: (Int) -> Unit, onReset: () -> Unit) {
        content.addView(hero(), LinearLayout.LayoutParams(MATCH_PARENT, ui.dp(162)))
        content.space(13)

        val progress = ui.column().apply {
            background = ui.rounded(Ui.PANEL, 14, Ui.LINE)
            setPadding(ui.dp(13), ui.dp(8), ui.dp(13), ui.dp(11))
        }
        val progressRow = ui.row().apply { minimumHeight = ui.dp(38) }
        val progressText = solved.size.toString() + " of " + drills.size + " drills solved"
        progressRow.addView(ui.text(progressText, 15f, bold = true),
            LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        if (solved.isNotEmpty()) {
            progressRow.addView(button("Reset") {
                AlertDialog.Builder(activity)
                    .setTitle("Reset Tactics Lab progress?")
                    .setMessage("This clears your completed drills and lets you start again.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Reset") { _, _ ->
                        solved.clear()
                        selectedMoves.clear()
                        persistProgress()
                        onReset()
                    }
                    .show()
            }.apply { contentDescription = "Reset Tactics Lab progress" })
        }
        progress.addView(progressRow, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        progress.space(3)

        val segments = ui.row()
        drills.forEachIndexed { index, drill ->
            val segment = View(activity).apply {
                background = ui.rounded(if (drill.id in solved) Ui.RED else Ui.LINE, 3)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            segments.addView(segment, LinearLayout.LayoutParams(0, ui.dp(4), 1f).apply {
                if (index > 0) marginStart = ui.dp(5)
            })
        }
        progress.addView(segments, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        content.addView(progress, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        content.space(13)

        drills.forEachIndexed { index, drill ->
            val row = ui.row().apply {
                setPadding(ui.dp(13), ui.dp(9), ui.dp(13), ui.dp(9))
                minimumHeight = ui.dp(67)
                background = clickableSurface(Ui.PANEL, 13, Ui.LINE)
                isFocusable = true
                setOnClickListener { onOpen(index) }
            }
            val label = ui.column().apply {
                addView(kicker(drill.category))
                space(4)
                addView(ui.text(drill.title, 17f, bold = true))
            }
            row.addView(label, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            val state = if (drill.id in solved) "Solved  ›" else "›"
            row.addView(ui.text(state, if (drill.id in solved) 13f else 24f, Ui.RED, bold = true))
            content.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            content.space(7)
        }
    }

    private fun hero(): View {
        val hero = FrameLayout(activity).apply {
            background = ui.rounded(Ui.PANEL, 17)
            clipToOutline = true
        }
        hero.addView(ImageView(activity).apply {
            setImageResource(R.drawable.tactics_hero)
            scaleType = ImageView.ScaleType.CENTER_CROP
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        hero.addView(View(activity).apply {
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(0xfaffffff.toInt(), 0xe0ffffff.toInt(), 0x17ffffff))
        }, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        val copy = ui.column().apply {
            setPadding(ui.dp(16), 0, ui.dp(4), ui.dp(14))
            addView(headline("TACTICS LAB", 34f))
            space(5)
            addView(ui.text("Read the pitch and choose your next move.", 14f, Ui.INK))
        }
        hero.addView(copy, FrameLayout.LayoutParams(ui.dp(251), WRAP_CONTENT, Gravity.BOTTOM or Gravity.START))
        return hero
    }

    private fun renderDrill(content: LinearLayout, index: Int, onList: () -> Unit, onNext: () -> Unit) {
        val drill = drills[index]
        var selection = selectedMoves[drill.id] ?: if (drill.id in solved) drill.correctIndex else null
        val toolbar = ui.row()
        toolbar.addView(button("‹  All drills", onPress = onList))
        toolbar.addView(View(activity), LinearLayout.LayoutParams(0, 1, 1f))
        toolbar.addView(ui.text("Drill " + (index + 1) + " of " + drills.size, 12f, Ui.MUTED, bold = true))
        content.addView(toolbar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        content.space(11)
        content.addView(kicker(drill.category))
        content.space(3)
        content.addView(headline(drill.title, 28f))
        content.space(5)
        content.addView(ui.text(drill.situation, 14f, Ui.INK).apply {
            setLineSpacing(ui.dp(3).toFloat(), 1f)
        })
        content.space(10)

        val pitch = TacticsPitch(activity, drill)
        content.addView(pitch, LinearLayout.LayoutParams(MATCH_PARENT, ui.dp(205)))
        content.space(6)
        val legend = ui.row().apply { minimumHeight = ui.dp(22) }
        legend.addView(legendEntry("Your team", Ui.RED, true))
        legend.addView(legendEntry("Opponent", Ui.INK, false).apply { setPadding(ui.dp(12), 0, 0, 0) })
        legend.addView(View(activity), LinearLayout.LayoutParams(0, 1, 1f))
        legend.addView(ui.text(if (drill.defending) "← Opponents attack" else "Attack →", 11f, Ui.MUTED))
        content.addView(legend, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        content.space(9)

        val response = ui.column().apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        val choices = mutableListOf<LinearLayout>()
        val badges = mutableListOf<TextView>()
        fun updateChoice(reveal: Boolean) {
            pitch.highlight(selection)
            choices.forEachIndexed { choiceIndex, row ->
                val chosen = choiceIndex == selection
                row.isSelected = chosen
                row.background = clickableSurface(
                    if (chosen) SELECTED else Ui.PANEL,
                    12,
                    if (chosen) Ui.RED else Ui.LINE
                )
                badges[choiceIndex].setTextColor(if (chosen) Ui.BG else Ui.MUTED)
                badges[choiceIndex].background = ui.rounded(if (chosen) Ui.RED else Ui.PANEL_ALT, 8)
            }
            response.removeAllViews()
            val chosen = selection ?: return
            val correct = chosen == drill.correctIndex
            val feedback = ui.column().apply {
                setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(11))
                background = ui.rounded(if (correct) SELECTED else Ui.PANEL, 13, if (correct) Ui.RED else Ui.LINE)
                addView(ui.text(if (correct) "Correct decision" else "Try another move", 14f, Ui.RED, bold = true))
                space(5)
                addView(ui.text(drill.moves[chosen].feedback, 13f, Ui.INK).apply {
                    setLineSpacing(ui.dp(2).toFloat(), 1f)
                })
            }
            response.space(3)
            response.addView(feedback, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            response.space(8)
            if (reveal) feedback.post {
                feedback.requestRectangleOnScreen(Rect(0, 0, feedback.width, feedback.height), false)
            }
        }

        drill.moves.forEachIndexed { choiceIndex, move ->
            val row = ui.row().apply {
                setPadding(ui.dp(9), ui.dp(6), ui.dp(10), ui.dp(6))
                minimumHeight = ui.dp(45)
                isFocusable = true
                setOnClickListener {
                    selection = choiceIndex
                    selectedMoves[drill.id] = choiceIndex
                    if (choiceIndex == drill.correctIndex && solved.add(drill.id)) persistProgress()
                    updateChoice(reveal = true)
                }
            }
            val badge = ui.text(('A' + choiceIndex).toString(), 12f, Ui.MUTED, bold = true).apply {
                gravity = Gravity.CENTER
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            row.addView(badge, LinearLayout.LayoutParams(ui.dp(26), ui.dp(26)))
            row.addView(ui.text(move.label, 14f, bold = true).apply {
                setPadding(ui.dp(9), 0, 0, 0)
            }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            choices.add(row)
            badges.add(badge)
            content.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            content.space(6)
        }
        content.addView(response, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        val next = if (index + 1 < drills.size) "Next drill  ›" else "Back to all drills  ›"
        content.addView(button(next, onPress = onNext), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        updateChoice(reveal = false)
    }

    private fun legendEntry(label: String, color: Int, circle: Boolean): LinearLayout = ui.row().apply {
        addView(View(activity).apply {
            background = ui.rounded(color, if (circle) 8 else 2)
        }, LinearLayout.LayoutParams(ui.dp(8), ui.dp(8)))
        addView(ui.text(label, 11f, Ui.MUTED).apply { setPadding(ui.dp(5), 0, 0, 0) })
    }

    private fun persistProgress() {
        prefs.edit().putStringSet(SOLVED_DRILLS, solved.toSet()).apply()
    }

    private fun button(label: String, onPress: () -> Unit): TextView =
        ui.text(label, 13f, Ui.INK, bold = true).apply {
            gravity = Gravity.CENTER
            minimumHeight = ui.dp(44)
            setPadding(ui.dp(12), ui.dp(5), ui.dp(12), ui.dp(5))
            background = clickableSurface(Ui.PANEL_ALT, 11, Ui.LINE)
            isFocusable = true
            setOnClickListener { onPress() }
        }

    private fun kicker(text: String): TextView = ui.text(text, 10f, Ui.RED, bold = true).apply {
        letterSpacing = 0.12f
    }

    private fun headline(text: String, size: Float): TextView = ui.text(text, size, Ui.INK, bold = true).apply {
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    }

    private fun clickableSurface(fill: Int, radius: Int, stroke: Int) =
        RippleDrawable(ColorStateList.valueOf(0x2417171a), ui.rounded(fill, radius, stroke), null)

    private fun LinearLayout.space(height: Int) {
        addView(View(activity), LinearLayout.LayoutParams(1, ui.dp(height)))
    }

    companion object {
        private const val SOLVED_DRILLS = "solved_drills"
        private const val SELECTED = 0xfffbe9ed.toInt()
    }
}

private class TacticsPitch(context: Context, private val drill: TacticalDrill) : View(context) {
    private val ui = Ui(context)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val field = RectF()
    private val arrowHead = Path()
    private val dash = DashPathEffect(floatArrayOf(ui.dp(6).toFloat(), ui.dp(4).toFloat()), 0f)
    private var selected: Int? = null

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        highlight(null)
    }

    fun highlight(index: Int?) {
        selected = index
        val move = index?.let { drill.moves[it] }
        contentDescription = "Tactical pitch. " + drill.pitchDescription +
            if (move == null) "" else " Highlighted move. " + move.label + "."
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val horizontal = ui.dp(14).toFloat()
        val vertical = ui.dp(9).toFloat()
        field.set(horizontal, vertical, width - horizontal, height - vertical)
        fill(BOARD)
        canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(),
            ui.dp(13).toFloat(), ui.dp(13).toFloat(), paint)
        if (field.width() <= 0f || field.height() <= 0f) return

        drawField(canvas)
        selected?.let { index -> drawMove(canvas, drill.moves[index]) }
        drill.players.forEach { drawPlayer(canvas, it) }
        drill.players.firstOrNull { it.inPossession }?.let { drawPossessionMarker(canvas, it.spot) }
    }

    private fun drawField(canvas: Canvas) {
        val stripeWidth = field.width() / 8
        repeat(8) { index ->
            fill(if (index % 2 == 0) TURF else TURF_LIGHT)
            val left = field.left + stripeWidth * index
            canvas.drawRect(left, field.top, left + stripeWidth, field.bottom, paint)
        }

        stroke(MARKING, ui.dp(1).toFloat())
        canvas.drawRect(field, paint)
        canvas.drawLine(field.centerX(), field.top, field.centerX(), field.bottom, paint)
        canvas.drawCircle(field.centerX(), field.centerY(), field.height() * 0.175f, paint)
        canvas.drawRect(x(0f), y(0.23f), x(0.16f), y(0.77f), paint)
        canvas.drawRect(x(0.84f), y(0.23f), x(1f), y(0.77f), paint)
        canvas.drawRect(x(0f), y(0.37f), x(0.065f), y(0.63f), paint)
        canvas.drawRect(x(0.935f), y(0.37f), x(1f), y(0.63f), paint)
        val goalDepth = ui.dp(6).toFloat()
        canvas.drawRect(field.left - goalDepth, y(0.41f), field.left, y(0.59f), paint)
        canvas.drawRect(field.right, y(0.41f), field.right + goalDepth, y(0.59f), paint)
        fill(MARKING)
        canvas.drawCircle(field.centerX(), field.centerY(), ui.dp(1).toFloat(), paint)
        canvas.drawCircle(x(0.115f), field.centerY(), ui.dp(1).toFloat(), paint)
        canvas.drawCircle(x(0.885f), field.centerY(), ui.dp(1).toFloat(), paint)
    }

    private fun drawMove(canvas: Canvas, move: TacticalMove) {
        move.route.zipWithNext().forEach { (start, end) ->
            val fromX = x(start.x)
            val fromY = y(start.y)
            val toX = x(end.x)
            val toY = y(end.y)
            val distance = hypot(toX - fromX, toY - fromY)
            if (distance < ui.dp(3)) return@forEach
            val unitX = (toX - fromX) / distance
            val unitY = (toY - fromY) / distance
            val inset = minOf(ui.dp(11).toFloat(), distance / 4f)
            val tipX = toX - unitX * inset
            val tipY = toY - unitY * inset
            val headLength = ui.dp(8).toFloat()
            val headHalfWidth = ui.dp(4).toFloat()

            stroke(Ui.BG, ui.dp(5).toFloat())
            canvas.drawLine(fromX, fromY, tipX, tipY, paint)
            stroke(ROUTE, ui.dp(3).toFloat())
            if (move.playerRun) paint.pathEffect = dash
            canvas.drawLine(fromX, fromY, tipX, tipY, paint)

            val baseX = tipX - unitX * headLength
            val baseY = tipY - unitY * headLength
            arrowHead.reset()
            arrowHead.moveTo(tipX, tipY)
            arrowHead.lineTo(baseX - unitY * headHalfWidth, baseY + unitX * headHalfWidth)
            arrowHead.lineTo(baseX + unitY * headHalfWidth, baseY - unitX * headHalfWidth)
            arrowHead.close()
            fill(ROUTE)
            canvas.drawPath(arrowHead, paint)
        }
    }

    private fun drawPlayer(canvas: Canvas, player: PitchPlayer) {
        val cx = x(player.spot.x)
        val cy = y(player.spot.y)
        val radius = ui.dp(10).toFloat()
        fill(Ui.BG)
        if (player.yours) {
            canvas.drawCircle(cx, cy, radius + ui.dp(1), paint)
            fill(Ui.RED)
            canvas.drawCircle(cx, cy, radius, paint)
        } else {
            canvas.drawRoundRect(cx - radius - 1f, cy - radius - 1f, cx + radius + 1f, cy + radius + 1f,
                ui.dp(4).toFloat(), ui.dp(4).toFloat(), paint)
            fill(Ui.INK)
            canvas.drawRoundRect(cx - radius, cy - radius, cx + radius, cy + radius,
                ui.dp(3).toFloat(), ui.dp(3).toFloat(), paint)
        }
        fill(Ui.BG)
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = Typeface.DEFAULT_BOLD
        paint.textSize = ui.dp(10).toFloat()
        canvas.drawText(player.number.toString(), cx, cy - (paint.ascent() + paint.descent()) / 2f, paint)
    }

    private fun drawPossessionMarker(canvas: Canvas, spot: FieldSpot) {
        val cx = x(spot.x) + ui.dp(10)
        val cy = y(spot.y) + ui.dp(9)
        fill(Ui.BG)
        canvas.drawCircle(cx, cy, ui.dp(5).toFloat(), paint)
        fill(Ui.INK)
        canvas.drawCircle(cx, cy, ui.dp(3).toFloat(), paint)
    }

    private fun x(fraction: Float): Float = field.left + field.width() * fraction
    private fun y(fraction: Float): Float = field.top + field.height() * fraction

    private fun fill(color: Int) {
        paint.color = color
        paint.style = Paint.Style.FILL
        paint.pathEffect = null
    }

    private fun stroke(color: Int, width: Float) {
        paint.color = color
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = width
        paint.strokeCap = Paint.Cap.ROUND
        paint.pathEffect = null
    }

    companion object {
        private const val BOARD = 0xff121716.toInt()
        private const val TURF = 0xff1a2521.toInt()
        private const val TURF_LIGHT = 0xff202d27.toInt()
        private const val MARKING = 0xff78847b.toInt()
        private const val ROUTE = 0xffff8180.toInt()
    }
}

private data class FieldSpot(val x: Float, val y: Float)

private data class PitchPlayer(
    val number: Int,
    val spot: FieldSpot,
    val yours: Boolean,
    val inPossession: Boolean = false
)

private data class TacticalMove(
    val label: String,
    val feedback: String,
    val route: List<FieldSpot>,
    val playerRun: Boolean = false
)

private data class TacticalDrill(
    val id: String,
    val category: String,
    val title: String,
    val situation: String,
    val pitchDescription: String,
    val players: List<PitchPlayer>,
    val moves: List<TacticalMove>,
    val correctIndex: Int,
    val defending: Boolean = false
)

private fun spot(x: Float, y: Float) = FieldSpot(x, y)

private fun red(number: Int, x: Float, y: Float, inPossession: Boolean = false) =
    PitchPlayer(number, spot(x, y), yours = true, inPossession = inPossession)

private fun white(number: Int, x: Float, y: Float, inPossession: Boolean = false) =
    PitchPlayer(number, spot(x, y), yours = false, inPossession = inPossession)

private val drills = listOf(
    TacticalDrill(
        id = "first_press",
        category = "BUILD-UP",
        title = "Beat the first press",
        situation = "Two forwards are closing down your center backs. Your pivot is marked, but the far fullback has space.",
        pitchDescription = "Red No. 4 has possession. Red No. 5 is across the back line, and red No. 2 is free near the far touchline.",
        players = listOf(
            red(4, .17f, .72f, inPossession = true), red(5, .17f, .34f), red(2, .37f, .15f),
            red(6, .43f, .52f), red(8, .56f, .34f), red(7, .74f, .17f), red(9, .68f, .60f),
            white(9, .29f, .65f), white(11, .33f, .41f), white(6, .47f, .47f),
            white(3, .67f, .35f), white(4, .75f, .72f)
        ),
        moves = listOf(
            TacticalMove(
                "Force the pass into the pivot",
                "The pass sends No. 6 into pressure from both sides. A turnover here would leave a short route to your goal.",
                listOf(spot(.17f, .72f), spot(.43f, .52f))
            ),
            TacticalMove(
                "Go around the press via No. 5",
                "No. 5 can switch the angle and find No. 2 on the far side. Two short passes move play beyond the pressing pair.",
                listOf(spot(.17f, .72f), spot(.17f, .34f), spot(.37f, .15f))
            ),
            TacticalMove(
                "Carry into the central lane",
                "Carrying inside closes the angle to No. 5 and gives the nearest forward a chance to trap you.",
                listOf(spot(.17f, .72f), spot(.34f, .68f), spot(.45f, .60f)),
                playerRun = true
            )
        ),
        correctIndex = 1
    ),
    TacticalDrill(
        id = "counterpress",
        category = "TRANSITION",
        title = "Escape the counterpress",
        situation = "You win possession in midfield. Three opponents close in at once, leaving the far winger free.",
        pitchDescription = "Red No. 8 has possession near the center circle. Red No. 7 is wide on the far side. The opposing center back is tight to red No. 9.",
        players = listOf(
            red(8, .48f, .61f, inPossession = true), red(7, .72f, .16f), red(9, .77f, .53f),
            red(6, .33f, .39f), red(11, .68f, .85f), red(5, .24f, .59f),
            white(6, .48f, .42f), white(8, .58f, .63f), white(11, .39f, .69f),
            white(4, .75f, .42f), white(3, .80f, .78f)
        ),
        moves = listOf(
            TacticalMove(
                "Play early to the far winger",
                "The diagonal releases No. 7 before the defenders can shift across. The winger can receive facing goal with room to run.",
                listOf(spot(.48f, .61f), spot(.72f, .16f))
            ),
            TacticalMove(
                "Keep possession under pressure",
                "Shielding buys a moment, but the closing players can surround No. 8. The open wing may disappear while you wait.",
                listOf(spot(.48f, .61f), spot(.49f, .72f), spot(.52f, .69f)),
                playerRun = true
            ),
            TacticalMove(
                "Force a straight pass to No. 9",
                "The center back can step into the pass or pressure No. 9 on the first touch. The diagonal has a clearer lane.",
                listOf(spot(.48f, .61f), spot(.77f, .53f))
            )
        ),
        correctIndex = 0
    ),
    TacticalDrill(
        id = "delay_counter",
        category = "DEFENDING",
        title = "Delay the breakaway",
        situation = "The opponents break toward your goal. You are the nearest center back, with one teammate recovering behind the play.",
        pitchDescription = "White No. 7 has possession on the near side and attacks left. Red No. 5 protects the middle, while red No. 4 tracks back.",
        players = listOf(
            red(5, .28f, .50f), red(2, .23f, .25f), red(4, .53f, .43f),
            red(1, .05f, .50f), red(6, .48f, .26f),
            white(7, .44f, .67f, inPossession = true), white(9, .37f, .34f),
            white(11, .48f, .86f), white(8, .66f, .51f)
        ),
        moves = listOf(
            TacticalMove(
                "Step out and tackle immediately",
                "A missed tackle removes you from the play. No. 7 can slip inside and send the central runner through.",
                listOf(spot(.28f, .50f), spot(.44f, .67f)),
                playerRun = true
            ),
            TacticalMove(
                "Drop diagonally and protect the middle",
                "Dropping toward goal keeps your body between the dribbler and the central runner. It forces the dribbler wide and gives No. 4 time to recover.",
                listOf(spot(.28f, .50f), spot(.25f, .56f), spot(.17f, .61f)),
                playerRun = true
            ),
            TacticalMove(
                "Follow the wide runner to the touchline",
                "Chasing the widest runner opens the direct lane to goal. Stay inside first and let the attack travel away from danger.",
                listOf(spot(.28f, .50f), spot(.27f, .83f), spot(.39f, .89f)),
                playerRun = true
            )
        ),
        correctIndex = 1,
        defending = true
    ),
    TacticalDrill(
        id = "cutback",
        category = "FINISHING",
        title = "Find the cutback",
        situation = "Your winger reaches the byline. Two defenders retreat toward goal while a teammate arrives unmarked at the edge of the box.",
        pitchDescription = "Red No. 11 dribbles near the right byline. Red No. 8 is free behind the defenders, and red No. 7 is marked at the far post.",
        players = listOf(
            red(11, .94f, .82f, inPossession = true), red(8, .78f, .52f), red(7, .86f, .21f),
            red(9, .88f, .40f), red(2, .65f, .77f), white(1, .965f, .50f),
            white(5, .91f, .67f), white(4, .92f, .42f), white(2, .92f, .23f),
            white(6, .67f, .40f)
        ),
        moves = listOf(
            TacticalMove(
                "Shoot from the tight angle",
                "The goalkeeper covers the near post and the goal looks narrow from the byline. There is a clearer shot available from the middle.",
                listOf(spot(.94f, .82f), spot(1f, .56f))
            ),
            TacticalMove(
                "Loft a cross toward the far post",
                "No. 7 is marked and the high cross gives the defenders time to turn. A ground pass behind them reaches space sooner.",
                listOf(spot(.94f, .82f), spot(.965f, .49f), spot(.86f, .21f))
            ),
            TacticalMove(
                "Cut it back to No. 8",
                "The backward pass takes the retreating defenders out of the play. No. 8 can arrive facing goal for a first-time shot.",
                listOf(spot(.94f, .82f), spot(.78f, .52f))
            )
        ),
        correctIndex = 2
    )
)

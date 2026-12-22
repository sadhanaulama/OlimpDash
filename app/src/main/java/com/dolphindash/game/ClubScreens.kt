package com.dolphindash.game

import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.util.AtomicFile
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.exp
import kotlin.random.Random

class ClubScreens(private val activity: MainActivity) {
    private val ui = Ui(activity)
    private val preferences = activity.getSharedPreferences("club_profile", Context.MODE_PRIVATE)
    private val practiceStore = PracticeStore(File(activity.filesDir, "practice.json"))
    private var practiceState = practiceStore.load()
    private var fixtureIndex = 0
    private var prediction = Prediction.HOME
    private var stakeDraft = "100"
    private var practiceNotice = ""
    private var profileDraft: String? = null
    private var profileNotice = ""

    fun practice(): View = page { content ->
        val fixture = fixtures[fixtureIndex]
        content.addView(heading("PRACTICE"))
        content.space(4)
        content.addView(ui.text("Predict the result of a fictional fixture.", 14f, Ui.MUTED))
        content.space(14)

        val balance = ui.row().apply {
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(0xff381a22.toInt(), Ui.PANEL)
            ).apply {
                cornerRadius = ui.dp(15).toFloat()
                setStroke(ui.dp(1), Ui.LINE)
            }
            pad(14, 11, 14, 11)
        }
        val balanceCopy = ui.column().apply {
            addView(ui.text("VIRTUAL POINTS", 10f, Ui.RED, bold = true).apply { letterSpacing = 0.1f })
            space(2)
            addView(heading(points(practiceState.balance), 29f))
        }
        balance.addView(balanceCopy, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        balance.addView(ui.text("For practice only", 12f, Ui.MUTED))
        content.addView(balance, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        content.space(12)

        val fixtureCard = card().apply {
            val fixtureHeader = ui.row().apply { gravity = Gravity.CENTER_VERTICAL }
            fixtureHeader.addView(
                ui.text("SIMULATED FIXTURE", 10f, Ui.RED, bold = true).apply { letterSpacing = 0.1f },
                LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
            )
            fixtureHeader.addView(action("Change fixture") {
                chooseFixture()
            }, LinearLayout.LayoutParams(WRAP_CONTENT, ui.dp(44)))
            addView(fixtureHeader, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            val fixtureTeams = ui.row().apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(ui.text(fixture.home, 16f, bold = true), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
                addView(ui.text("VS", 10f, Ui.MUTED, bold = true).apply { pad(5, 0, 5, 0) })
                addView(ui.text(fixture.away, 16f, bold = true).apply {
                    gravity = Gravity.END
                }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            }
            space(5)
            addView(fixtureTeams, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
        content.addView(fixtureCard, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        content.space(12)

        content.addView(sectionTitle("Your prediction"))
        content.space(8)
        val picks = ui.row()
        val pickButtons = mutableMapOf<Prediction, TextView>()
        fun updatePicks() {
            pickButtons.forEach { (pick, button) ->
                val selected = pick == prediction
                button.isSelected = selected
                button.background = surface(
                    if (selected) 0xff381a22.toInt() else Ui.PANEL,
                    11,
                    if (selected) Ui.RED else Ui.LINE
                )
                button.setTextColor(if (selected) Ui.RED else Ui.INK)
            }
        }
        Prediction.entries.forEachIndexed { index, pick ->
            val button = action(pick.label) {
                prediction = pick
                updatePicks()
            }
            pickButtons[pick] = button
            picks.addView(button, LinearLayout.LayoutParams(0, ui.dp(45), 1f).apply {
                if (index > 0) marginStart = ui.dp(8)
            })
        }
        updatePicks()
        content.addView(picks, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        content.space(8)

        val controls = ui.row().apply { gravity = Gravity.CENTER_VERTICAL }
        val stake = input("Points to use", stakeDraft, 6).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            imeOptions = EditorInfo.IME_ACTION_DONE
            contentDescription = "Points to use"
            onTextChanged { stakeDraft = it }
        }
        controls.addView(stake, LinearLayout.LayoutParams(ui.dp(102), ui.dp(47)))
        controls.addView(action("Simulate fixture", primary = true) {
            hideKeyboard()
            simulate(fixture)
        }, LinearLayout.LayoutParams(0, ui.dp(47), 1f).apply { marginStart = ui.dp(8) })
        content.addView(controls, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        content.space(8)
        val practiceHint = practiceNotice.ifEmpty { "A correct prediction doubles the points you use." }
        content.addView(ui.text(practiceHint, 12f, if (practiceNotice.isEmpty()) Ui.MUTED else Ui.RED))
        practiceState.rounds.firstOrNull()?.let { round ->
            content.space(14)
            content.addView(roundCard(round, featured = true))
            if (practiceState.rounds.size > 1) {
                content.space(17)
                content.addView(sectionTitle("Practice history"))
                practiceState.rounds.drop(1).forEach { previous ->
                    content.space(8)
                    content.addView(roundCard(previous, featured = false))
                }
            }
        }
    }

    private fun chooseFixture() {
        val options = fixtures.map { it.home + " vs " + it.away }.toTypedArray()
        val dialog = AlertDialog.Builder(activity, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Choose a fixture")
            .setSingleChoiceItems(options, fixtureIndex) { selection, index ->
                fixtureIndex = index
                practiceNotice = ""
                selection.dismiss()
                activity.refreshScreen()
            }
            .setNegativeButton("Cancel", null)
            .show()
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(Ui.RED)
    }

    private fun simulate(fixture: PracticeFixture) {
        val stake = stakeDraft.toIntOrNull() ?: 0
        if (stake < 1 || stake.toLong() > practiceState.balance) {
            practiceNotice = if (practiceState.balance == 0L) {
                "Reset your practice points in Profile to continue."
            } else {
                "Enter a point amount within your available balance."
            }
            activity.refreshScreen()
            return
        }
        val homeScore = score(fixture.homeRating / 47.0)
        val awayScore = score(fixture.awayRating / 55.0)
        val actual = when {
            homeScore > awayScore -> Prediction.HOME
            awayScore > homeScore -> Prediction.AWAY
            else -> Prediction.DRAW
        }
        val change = if (actual == prediction) stake else -stake
        val round = PracticeRound(fixture.home, fixture.away, homeScore, awayScore, prediction, change)
        val next = PracticeState(
            practiceState.balance + change,
            (listOf(round) + practiceState.rounds).take(20)
        )
        if (practiceStore.save(next)) {
            practiceState = next
            practiceNotice = ""
        } else {
            practiceNotice = "Couldn’t save this round. Please try again."
        }
        activity.refreshScreen()
    }

    private fun roundCard(round: PracticeRound, featured: Boolean): View = card().apply {
        val summary = ui.row().apply { gravity = Gravity.CENTER_VERTICAL }
        val resultHeadline = if (featured) "LAST RESULT" else "SIMULATED RESULT"
        summary.addView(
            ui.text(resultHeadline, 10f, Ui.RED, bold = true).apply { letterSpacing = 0.1f },
            LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
        )
        val change = points(round.change.toLong())
        val signed = if (round.change > 0) "+$change" else change
        summary.addView(ui.text("$signed pts", 13f, Ui.INK, bold = true))
        addView(summary, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        space(5)
        val scoreline = round.home + "  " + round.homeScore + "–" + round.awayScore + "  " + round.away
        addView(ui.text(scoreline, 16f, Ui.INK, bold = true))
        space(3)
        val assessment = if (round.change > 0) "Correct" else "Missed"
        addView(ui.text("$assessment prediction · " + round.prediction.label, 12f, Ui.MUTED))
    }

    fun profile(): View = page { content ->
        val name = preferences.getString("display_name", "").orEmpty()
        val leagueId = activity.favoriteLeague()
        val league = MatchData.leagues.firstOrNull { it.id == leagueId }
        val displayName = name.ifBlank { "Match fan" }
        content.addView(heading("PROFILE"))
        content.space(14)

        val header = card().apply {
            val identity = ui.row().apply { gravity = Gravity.CENTER_VERTICAL }
            identity.addView(
                ui.text(displayName.take(1).uppercase(Locale.US), 22f, Ui.INK, bold = true).apply {
                    gravity = Gravity.CENTER
                    background = ui.rounded(Ui.RED_DARK, 14)
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                },
                LinearLayout.LayoutParams(ui.dp(50), ui.dp(50))
            )
            val copy = ui.column().apply {
                pad(11, 0, 0, 0)
                addView(ui.text(displayName, 19f, Ui.INK, bold = true))
                space(2)
                addView(ui.text(league?.name ?: "No favorite competition", 12f, Ui.MUTED))
            }
            identity.addView(copy, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(identity, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
        content.addView(header, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        content.space(14)

        content.addView(action("Privacy Policy", true, activity::openPolicy).apply {
            textSize = 17f
            minimumHeight = ui.dp(58)
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        content.space(14)

        content.addView(card().apply {
            addView(sectionTitle("Display name"))
            space(9)
            val field = input("Enter your name", profileDraft ?: name, 32).apply {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
                imeOptions = EditorInfo.IME_ACTION_DONE
                onTextChanged { profileDraft = it }
            }
            val saveName: () -> Unit = {
                preferences.edit().putString("display_name", field.text.toString().trim()).apply()
                profileDraft = null
                profileNotice = "Display name saved."
                hideKeyboard()
                activity.refreshScreen()
            }
            field.setOnEditorActionListener { _, actionId, _ ->
                if (actionId != EditorInfo.IME_ACTION_DONE) return@setOnEditorActionListener false
                saveName()
                true
            }
            val fieldRow = ui.row().apply { gravity = Gravity.CENTER_VERTICAL }
            fieldRow.addView(field, LinearLayout.LayoutParams(0, ui.dp(46), 1f))
            fieldRow.addView(action("Save", primary = true, onClick = saveName),
                LinearLayout.LayoutParams(WRAP_CONTENT, ui.dp(46)).apply { marginStart = ui.dp(8) })
            addView(fieldRow, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        content.space(10)

        content.addView(card().apply {
            addView(sectionTitle("Favorite competition"))
            space(4)
            addView(ui.text("Find your favorite faster in Competitions.", 12f, Ui.MUTED))
            space(7)
            addView(action((league?.name ?: "Choose a competition") + "  ›") {
                chooseFavorite(leagueId)
            }, LinearLayout.LayoutParams(MATCH_PARENT, ui.dp(43)))
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        content.space(10)

        content.addView(card().apply {
            addView(sectionTitle("Practice points"))
            space(3)
            addView(ui.text(points(practiceState.balance) + " points available", 13f, Ui.MUTED))
            space(8)
            addView(action("Reset practice") { confirmReset() }, LinearLayout.LayoutParams(WRAP_CONTENT, ui.dp(44)))
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        if (profileNotice.isNotEmpty()) {
            content.space(9)
            content.addView(ui.text(profileNotice, 12f, Ui.INK))
        }
    }

    private fun chooseFavorite(current: Int) {
        hideKeyboard()
        val leagues = MatchData.leagues
        val options = (listOf("No favorite") + leagues.map { it.name }).toTypedArray()
        val selected = leagues.indexOfFirst { it.id == current } + 1
        val dialog = AlertDialog.Builder(activity, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Favorite competition")
            .setSingleChoiceItems(options, selected) { picker, index ->
                activity.setFavoriteLeague(leagues.getOrNull(index - 1)?.id ?: 0)
                profileNotice = "Favorite competition saved."
                picker.dismiss()
                activity.refreshScreen()
            }
            .setNegativeButton("Cancel", null)
            .show()
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(Ui.RED)
    }

    private fun confirmReset() {
        hideKeyboard()
        val dialog = AlertDialog.Builder(activity, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Reset practice?")
            .setMessage("Your balance returns to 1,000 virtual points and your practice history is cleared.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Reset") { _, _ ->
                val fresh = PracticeState()
                if (practiceStore.save(fresh)) {
                    practiceState = fresh
                    stakeDraft = "100"
                    prediction = Prediction.HOME
                    practiceNotice = ""
                    profileNotice = "Practice reset."
                } else {
                    profileNotice = "Couldn’t reset practice. Please try again."
                }
                activity.refreshScreen()
            }
            .show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(Ui.RED)
    }

    private fun page(build: (LinearLayout) -> Unit): ScrollView {
        val content = ui.column().apply {
            pad(16, 13, 16, 18)
            isFocusableInTouchMode = true
        }
        build(content)
        return ScrollView(activity).apply {
            setBackgroundColor(Ui.BG)
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            addView(content, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            content.requestFocus()
        }
    }

    private fun heading(value: String, size: Float = 34f): TextView =
        ui.text(value, size, Ui.INK, bold = true).apply {
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            letterSpacing = 0.015f
        }

    private fun sectionTitle(value: String): TextView = ui.text(value, 16f, Ui.INK, bold = true)

    private fun card(): LinearLayout = ui.column().apply {
        background = ui.rounded(Ui.PANEL, 14, Ui.LINE)
        pad(13, 11, 13, 11)
    }

    private fun input(label: String, value: String, maximum: Int): EditText = EditText(activity).apply {
        background = ui.rounded(Ui.PANEL, 11, Ui.LINE)
        pad(11, 2, 11, 2)
        textSize = 14f
        setTextColor(Ui.INK)
        setHintTextColor(Ui.MUTED)
        hint = label
        isSingleLine = true
        filters = arrayOf(InputFilter.LengthFilter(maximum))
        setText(value)
    }

    private fun action(value: String, primary: Boolean = false, onClick: () -> Unit): TextView =
        ui.text(value, 13f, if (primary) Ui.BG else Ui.INK, bold = true).apply {
            background = surface(if (primary) Ui.RED else Ui.PANEL_ALT, 11, if (primary) 0 else Ui.LINE)
            gravity = Gravity.CENTER
            minimumHeight = ui.dp(44)
            isFocusable = true
            pad(11, 4, 11, 4)
            setOnClickListener { onClick() }
        }

    private fun surface(fill: Int, radius: Int, border: Int) =
        RippleDrawable(ColorStateList.valueOf(0x24f6f1f1), ui.rounded(fill, radius, border), null)

    private fun View.pad(left: Int, top: Int, right: Int, bottom: Int) {
        setPadding(ui.dp(left), ui.dp(top), ui.dp(right), ui.dp(bottom))
    }

    private fun LinearLayout.space(height: Int) {
        addView(View(activity), LinearLayout.LayoutParams(1, ui.dp(height)))
    }

    private fun EditText.onTextChanged(update: (String) -> Unit) {
        addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(value: Editable?) = update(value?.toString().orEmpty())
            override fun beforeTextChanged(value: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(value: CharSequence?, start: Int, before: Int, count: Int) = Unit
        })
    }

    private fun hideKeyboard() {
        val focus = activity.currentFocus ?: return
        activity.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(focus.windowToken, 0)
        focus.clearFocus()
    }
}

private enum class Prediction(val label: String) {
    HOME("Home win"),
    DRAW("Draw"),
    AWAY("Away win")
}

private data class PracticeFixture(
    val home: String,
    val away: String,
    val homeRating: Int,
    val awayRating: Int
)

private val fixtures = listOf(
    PracticeFixture("Northline FC", "Harbor City", 73, 67),
    PracticeFixture("Redwick United", "Summit Rovers", 66, 75),
    PracticeFixture("Milltown SC", "Kingsgate FC", 64, 62),
    PracticeFixture("Westhaven FC", "Rivergate Athletic", 72, 70)
)

private fun score(expectedGoals: Double): Int {
    val limit = exp(-expectedGoals)
    var likelihood = Random.nextDouble()
    var goals = 0
    while (likelihood > limit) {
        goals++
        likelihood *= Random.nextDouble()
    }
    return goals
}

private fun points(value: Long) = NumberFormat.getIntegerInstance(Locale.US).format(value)

private data class PracticeRound(
    val home: String,
    val away: String,
    val homeScore: Int,
    val awayScore: Int,
    val prediction: Prediction,
    val change: Int
) {
    fun toJson(): JSONObject = JSONObject()
        .put("home", home)
        .put("away", away)
        .put("homeScore", homeScore)
        .put("awayScore", awayScore)
        .put("prediction", prediction.name)
        .put("change", change)

    companion object {
        fun fromJson(json: JSONObject): PracticeRound = PracticeRound(
            json.getString("home"),
            json.getString("away"),
            json.getInt("homeScore"),
            json.getInt("awayScore"),
            Prediction.valueOf(json.getString("prediction")),
            json.getInt("change")
        )
    }
}

private data class PracticeState(
    val balance: Long = 1_000,
    val rounds: List<PracticeRound> = emptyList()
)

private class PracticeStore(file: File) {
    private val storage = AtomicFile(file)

    fun load(): PracticeState {
        return try {
            val saved = JSONObject(storage.readFully().toString(Charsets.UTF_8))
            val history = saved.getJSONArray("rounds")
            PracticeState(
                saved.getLong("balance").coerceAtLeast(0),
                List(history.length()) { index -> PracticeRound.fromJson(history.getJSONObject(index)) }
            )
        } catch (_: FileNotFoundException) {
            PracticeState()
        } catch (_: Exception) {
            PracticeState()
        }
    }

    fun save(state: PracticeState): Boolean {
        val rounds = JSONArray().apply { state.rounds.forEach { put(it.toJson()) } }
        val payload = JSONObject().put("balance", state.balance).put("rounds", rounds)
            .toString().toByteArray(Charsets.UTF_8)
        val output = try {
            storage.startWrite()
        } catch (_: IOException) {
            return false
        }
        return try {
            output.write(payload)
            storage.finishWrite(output)
            true
        } catch (_: IOException) {
            storage.failWrite(output)
            false
        }
    }
}

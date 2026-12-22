package com.dolphindash.game

import android.app.AlertDialog
import android.app.DatePickerDialog
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.LruCache
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.view.ViewCompat
import java.io.IOException
import java.net.URL
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import java.util.concurrent.Executors
import javax.net.ssl.HttpsURLConnection

class ScoresScreens(private val activity: MainActivity) {
    private val ui = Ui(activity)
    private var selectedDate = MatchData.today
    private var filter = MatchFilter.ALL
    private var competitionTab = CompetitionTab.FIXTURES

    private enum class MatchFilter(val label: String) {
        ALL("All"), LIVE("Live"), RESULTS("Results"), UPCOMING("Upcoming");

        fun includes(fixture: Fixture): Boolean = when (this) {
            ALL -> true
            LIVE -> fixture.isLive
            RESULTS -> fixture.isFinished
            UPCOMING -> fixture.statusShort in upcomingStatuses
        }
    }

    private enum class CompetitionTab(val label: String) {
        FIXTURES("Fixtures"), TABLE("Table"), SCORERS("Scorers")
    }

    fun matches(): View {
        val list = scoresList()
        val header = ui.column().apply { setPadding(ui.dp(16), 0, ui.dp(16), ui.dp(8)) }
        val dateLabel = ui.text("", 17f, bold = true).apply {
            gravity = Gravity.CENTER
            contentDescription = "Select match date"
        }
        val dateKind = ui.text("", 10f, Ui.RED, bold = true).apply {
            gravity = Gravity.CENTER
            letterSpacing = 0.14f
        }
        val dateColumn = ui.column().apply {
            gravity = Gravity.CENTER
            addView(dateKind)
            addView(dateLabel)
        }
        val filters = ui.row()
        val summary = sectionHeading("Fixtures")
        val refresh = action("Refresh", "Refresh matches", 13f)
        var matches: List<Fixture>? = null
        var loadFailed = false
        var requestId = 0

        fun render() {
            filters.removeAllViews()
            MatchFilter.entries.forEach { option ->
                filters.addView(segment(option.label, option == filter) {
                    filter = option
                    render()
                    list.setSelection(0)
                }, sharedCell(40, end = if (option == MatchFilter.UPCOMING) 0 else 6))
            }
            val data = matches
            if (data == null) {
                summary.text = "Fixtures"
                list.adapter = StaticAdapter(
                    if (loadFailed) listOf { message("Matches unavailable", "Check your connection and try again.") { refresh.performClick() } }
                    else listOf { progress("Loading matches") }
                )
                return
            }
            val items = data.filter(filter::includes)
            summary.text = when (filter) {
                MatchFilter.ALL -> "Fixtures"
                MatchFilter.LIVE -> "Live matches"
                MatchFilter.RESULTS -> "Results"
                MatchFilter.UPCOMING -> "Upcoming matches"
            }
            val entries = if (items.isEmpty()) {
                val emptyTitle = when (filter) {
                    MatchFilter.ALL -> "No matches"
                    MatchFilter.LIVE -> "No live matches"
                    MatchFilter.RESULTS -> "No results"
                    MatchFilter.UPCOMING -> "No upcoming matches"
                }
                listOf { message(emptyTitle, "Choose another date or filter.") }
            } else {
                items.map<Fixture, () -> View> { fixture -> { matchCard(fixture, showLeague = true) } }
            }
            list.adapter = StaticAdapter(entries)
        }

        fun load(date: LocalDate) {
            selectedDate = date
            val id = ++requestId
            val today = MatchData.today
            dateKind.text = when (date) {
                today -> "TODAY"
                today.minusDays(1) -> "YESTERDAY"
                today.plusDays(1) -> "TOMORROW"
                else -> date.year.toString()
            }
            dateLabel.text = date.format(dayFormat)
            matches = null
            loadFailed = false
            render()
            loadAsync({ prioritize(MatchData.fixtures(date)) }) { result ->
                if (id == requestId) {
                    matches = result.getOrNull()
                    loadFailed = result.isFailure
                    render()
                }
            }
        }

        header.addView(titleBar("Olimp Dash"), block(52))
        header.addView(matchHero(), block(150, bottom = 14))
        header.addView(ui.row().apply {
            gravity = Gravity.CENTER_VERTICAL
            background = ui.rounded(Ui.PANEL, 14, Ui.LINE)
            val previous = action("‹", "Previous match day", 32f) { load(selectedDate.minusDays(1)) }
            val next = action("›", "Next match day", 32f) { load(selectedDate.plusDays(1)) }
            addView(previous, LinearLayout.LayoutParams(ui.dp(46), LinearLayout.LayoutParams.MATCH_PARENT))
            addView(dateColumn, sharedCell(54))
            addView(next, LinearLayout.LayoutParams(ui.dp(46), LinearLayout.LayoutParams.MATCH_PARENT))
        }, block(56, bottom = 10))
        dateColumn.setOnClickListener {
            DatePickerDialog(activity, { _, year, month, day -> load(LocalDate.of(year, month + 1, day)) },
                selectedDate.year, selectedDate.monthValue - 1, selectedDate.dayOfMonth).show()
        }
        header.addView(filters, block(40, bottom = 12))
        header.addView(ui.row().apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(summary, sharedCell(34))
            refresh.setOnClickListener { load(selectedDate) }
            addView(refresh, LinearLayout.LayoutParams(ui.dp(65), ui.dp(42)))
        }, block(42))
        list.addHeaderView(header, null, false)
        load(selectedDate)
        return list
    }

    fun competitions(): View {
        val screen = ui.column().apply { setPadding(ui.dp(16), 0, ui.dp(16), 0) }
        val leaguePanel = ui.row().apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12))
            background = ui.rounded(Ui.PANEL, 17, Ui.LINE)
        }
        val tabs = ui.row()
        val list = scoresList().apply { setPadding(0, 0, 0, ui.dp(10)) }
        var league = MatchData.leagues.firstOrNull { it.id == activity.favoriteLeague() }
            ?: MatchData.leagues.first()
        var requestId = 0

        fun showError(retry: () -> Unit) {
            list.adapter = StaticAdapter(listOf { message("Competition unavailable", "Check your connection and try again.", retry) })
        }

        fun render() {
            val id = ++requestId
            val leagueId = league.id
            leaguePanel.removeAllViews()
            leaguePanel.addView(crest(league.logo, league.name, 50).apply {
                background = ui.rounded(Ui.INK, 12)
            })
            leaguePanel.addView(ui.column().apply {
                setPadding(ui.dp(12), 0, ui.dp(6), 0)
                addView(ui.text(league.country.uppercase(Locale.US), 10f, Ui.RED, bold = true).apply { letterSpacing = 0.13f })
                addView(ui.text(league.name, 21f, bold = true).apply { condensed() })
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            leaguePanel.addView(ui.text("⌄", 22f, Ui.MUTED).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(ui.dp(32), ui.dp(44)))
            leaguePanel.contentDescription = "Select competition, ${league.name}"

            tabs.removeAllViews()
            CompetitionTab.entries.forEach { tab ->
                tabs.addView(segment(tab.label, competitionTab == tab) {
                    competitionTab = tab
                    render()
                }, sharedCell(44, end = if (tab == CompetitionTab.SCORERS) 0 else 6))
            }
            list.adapter = StaticAdapter(listOf { progress("Loading ${competitionTab.label.lowercase(Locale.US)}") })
            when (competitionTab) {
                CompetitionTab.FIXTURES -> loadAsync({ competitionFixtures(leagueId) }) { result ->
                    if (id == requestId) {
                        val payload = result.getOrNull()
                        if (payload == null) showError(::render)
                        else list.adapter = StaticAdapter(competitionFixtureRows(payload, ::render))
                    }
                }
                CompetitionTab.TABLE -> loadAsync({ MatchData.standings(leagueId) }) { result ->
                    if (id == requestId) {
                        val standings = result.getOrNull()
                        if (standings == null) showError(::render)
                        else if (standings.isEmpty()) list.adapter = StaticAdapter(listOf { message("No standings yet", "The provider has no table for this competition.") })
                        else list.adapter = StaticAdapter(listOf({ tableRow(null) }) + standings.map { standing -> { tableRow(standing) } })
                    }
                }
                CompetitionTab.SCORERS -> loadAsync({ MatchData.scorers(leagueId) }) { result ->
                    if (id == requestId) {
                        val scorers = result.getOrNull()
                        if (scorers == null) showError(::render)
                        else if (scorers.isEmpty()) list.adapter = StaticAdapter(listOf { message("No scorers yet", "The provider has no scorer data for this competition.") })
                        else list.adapter = StaticAdapter(listOf({ headingRow("Top scorers", "GOALS") }) + scorers.map { scorer -> { scorerRow(scorer) } })
                    }
                }
            }
        }

        screen.addView(titleBar("Competitions"), block(58))
        screen.addView(leaguePanel, block(80, bottom = 14))
        screen.addView(tabs, block(44, bottom = 12))
        screen.addView(list, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        leaguePanel.setOnClickListener {
            val leagues = MatchData.leagues
            val checked = leagues.indexOfFirst { it.id == league.id }
            AlertDialog.Builder(activity)
                .setTitle("Choose a competition")
                .setSingleChoiceItems(leagues.map { it.name }.toTypedArray(), checked) { dialog, index ->
                    league = leagues[index]
                    activity.setFavoriteLeague(league.id)
                    dialog.dismiss()
                    render()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
        render()
        return screen
    }

    private data class LeagueFixtures(val upcoming: List<Fixture>?, val recent: List<Fixture>?)

    private fun competitionFixtures(leagueId: Int): LeagueFixtures {
        val upcoming = runCatching { MatchData.upcoming(leagueId) }.getOrNull()
        val recent = runCatching { MatchData.recent(leagueId) }.getOrNull()
        if (upcoming == null && recent == null) throw IOException("Competition fixtures unavailable")
        val upcomingIds = upcoming.orEmpty().mapTo(mutableSetOf()) { it.fixtureId }
        return LeagueFixtures(
            upcoming?.distinctBy { it.fixtureId }?.sortedBy { it.timestamp },
            recent?.filterNot { it.fixtureId in upcomingIds }?.distinctBy { it.fixtureId }?.sortedByDescending { it.timestamp }
        )
    }

    private fun competitionFixtureRows(data: LeagueFixtures, retry: () -> Unit): List<() -> View> = buildList {
        add { headingRow("Upcoming", "KICKOFF") }
        if (data.upcoming == null) add { message("Upcoming fixtures unavailable", "Try again to see the schedule.", retry) }
        else if (data.upcoming.isEmpty()) add { message("No upcoming fixtures", "Check back when the next round is scheduled.") }
        else data.upcoming.forEach { fixture -> add { matchCard(fixture, showLeague = false) } }

        add { headingRow("Recent", "RESULT") }
        if (data.recent == null) add { message("Recent results unavailable", "Try again to see the latest scores.", retry) }
        else if (data.recent.isEmpty()) add { message("No recent results", "Completed fixtures will appear here.") }
        else data.recent.forEach { fixture -> add { matchCard(fixture, showLeague = false) } }
    }

    private fun titleBar(title: String) = ui.row().apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(View(activity).apply { background = ui.rounded(Ui.RED, 2) }, LinearLayout.LayoutParams(ui.dp(4), ui.dp(23)))
        addView(ui.text(title, 24f, bold = true).apply {
            setPadding(ui.dp(10), 0, 0, 0)
            condensed()
        })
    }

    private fun matchHero(): View = FrameLayout(activity).apply {
        background = ui.rounded(Ui.PANEL, 17, Ui.LINE)
        clipToOutline = true
        addView(ImageView(activity).apply {
            setImageResource(R.drawable.stadium_hero)
            scaleType = ImageView.ScaleType.CENTER_CROP
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        addView(View(activity).apply {
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(0xf1ffffff.toInt(), 0xcaffffff.toInt(), 0x00ffffff))
        }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        addView(ui.column().apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(ui.dp(19), 0, ui.dp(19), 0)
            addView(ui.text("MATCH\nCENTER", 39f, bold = true).apply {
                condensed()
                setLineSpacing(ui.dp(-2).toFloat(), 0.96f)
            })
        }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
    }

    private fun matchCard(fixture: Fixture, showLeague: Boolean): View = ui.column().apply {
        setPadding(ui.dp(16), 0, ui.dp(16), ui.dp(8))
        if (!showLeague) setPadding(0, 0, 0, ui.dp(8))
        val card = ui.column().apply {
            background = ui.rounded(Ui.PANEL, 14, Ui.LINE)
            setPadding(ui.dp(12), ui.dp(8), ui.dp(10), ui.dp(9))
        }
        val top = ui.row().apply { gravity = Gravity.CENTER_VERTICAL }
        val context = if (showLeague) fixture.leagueName.ifBlank { "Match" } else matchDate(fixture)
        top.addView(ui.text(context.uppercase(Locale.US), 10f, Ui.MUTED, bold = true).apply {
            letterSpacing = 0.08f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }, sharedCell(22))
        top.addView(ui.text(status(fixture), 10f, if (fixture.isLive) Ui.RED else Ui.MUTED, bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(ui.dp(7), 0, ui.dp(7), 0)
            background = ui.rounded(if (fixture.isLive) 0xfffbe9ed.toInt() else Ui.PANEL_ALT, 6)
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, ui.dp(21)))
        card.addView(top, block(23, bottom = 4))
        card.addView(teamRow(fixture.homeName, fixture.homeLogo, fixture.homeGoals, fixture.isLive), block(28))
        card.addView(teamRow(fixture.awayName, fixture.awayLogo, fixture.awayGoals, fixture.isLive), block(28))
        addView(card)
    }

    private fun teamRow(team: String, logo: String, goals: Int?, live: Boolean) = ui.row().apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(crest(logo, team, 23).apply { background = ui.rounded(Ui.PANEL_ALT, 6) })
        addView(ui.text(team, 15f, bold = true).apply {
            setPadding(ui.dp(9), 0, 0, 0)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER_VERTICAL
        }, sharedCell(28))
        addView(ui.text(goals?.toString() ?: "–", 17f, if (live) Ui.RED else Ui.INK, bold = true).apply {
            condensed()
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(ui.dp(36), ui.dp(28)))
    }

    private fun tableRow(standing: Standing?): View = ui.row().apply {
        val header = standing == null
        gravity = Gravity.CENTER_VERTICAL
        setPadding(ui.dp(5), 0, ui.dp(5), 0)
        layoutParams = AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(if (header) 35 else 46))
        if (header || standing?.rank?.rem(2) == 1) background = ui.rounded(Ui.PANEL, 8)
        val rank = standing?.rank
        addView(tableCell(rank?.toString() ?: "#", 26, if (rank != null && rank <= 4) Ui.RED else Ui.MUTED, bold = true))
        addView(ui.row().apply {
            gravity = Gravity.CENTER_VERTICAL
            if (standing != null) addView(crest(standing.teamLogo, standing.teamName, 20))
            addView(ui.text(standing?.teamName ?: "TEAM", if (header) 11f else 13f, if (header) Ui.MUTED else Ui.INK, bold = true).apply {
                if (!header) setPadding(ui.dp(6), 0, ui.dp(2), 0)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        addView(tableCell(standing?.played?.toString() ?: "P", 23))
        addView(tableCell(standing?.win?.toString() ?: "W", 23))
        addView(tableCell(standing?.draw?.toString() ?: "D", 23))
        addView(tableCell(standing?.lose?.toString() ?: "L", 23))
        val difference = standing?.goalDifference?.let { if (it > 0) "+$it" else it.toString() }
        addView(tableCell(difference ?: "GD", 30))
        addView(tableCell(standing?.points?.toString() ?: "PTS", 35, Ui.INK, true))
    }

    private fun tableCell(label: String, width: Int, color: Int = Ui.MUTED, bold: Boolean = false) =
        ui.text(label, 12f, color, bold).apply {
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(ui.dp(width), LinearLayout.LayoutParams.MATCH_PARENT)
        }

    private fun scorerRow(scorer: Scorer): View = ui.column().apply {
        setPadding(0, 0, 0, ui.dp(7))
        addView(ui.row().apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(ui.dp(10), 0, ui.dp(10), 0)
            background = ui.rounded(Ui.PANEL, 12, Ui.LINE)
            addView(ui.text(scorer.rank.toString(), 14f, if (scorer.rank <= 3) Ui.RED else Ui.MUTED, true).apply {
                gravity = Gravity.CENTER
            }, LinearLayout.LayoutParams(ui.dp(24), ui.dp(56)))
            addView(crest(scorer.photo, scorer.playerName, 41, avatar = true).apply { background = ui.rounded(Ui.PANEL_ALT, 12) })
            addView(ui.column().apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(ui.dp(10), 0, ui.dp(6), 0)
                addView(ui.text(scorer.playerName, 15f, bold = true).apply {
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                })
                addView(ui.text(scorer.teamName, 12f, Ui.MUTED).apply {
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                })
            }, sharedCell(56))
            addView(ui.text(scorer.goals.toString(), 25f, Ui.INK, bold = true).apply {
                gravity = Gravity.CENTER
                condensed()
                contentDescription = "${scorer.goals} goals"
            }, LinearLayout.LayoutParams(ui.dp(45), ui.dp(56)))
        }, block(57))
    }

    private fun headingRow(title: String, metric: String = "") = ui.row().apply {
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(39))
        addView(sectionHeading(title), sharedCell(38))
        if (metric.isNotEmpty()) addView(ui.text(metric, 10f, Ui.MUTED, bold = true).apply {
            letterSpacing = 0.12f
            gravity = Gravity.CENTER
            setPadding(0, 0, ui.dp(12), 0)
        })
    }

    private fun sectionHeading(title: String) = ui.text(title, 20f, bold = true).apply {
        condensed()
        gravity = Gravity.CENTER_VERTICAL
        ViewCompat.setAccessibilityHeading(this, true)
    }

    private fun segment(label: String, selected: Boolean, click: () -> Unit) = action(label, label, 13f, click).apply {
        background = ui.rounded(if (selected) Ui.RED else Ui.PANEL, 10, if (selected) 0 else Ui.LINE)
        setTextColor(if (selected) Ui.BG else Ui.MUTED)
        isSelected = selected
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private fun action(label: String, description: String, size: Float, click: (() -> Unit)? = null) =
        ui.text(label, size, Ui.RED, bold = true).apply {
            gravity = Gravity.CENTER
            contentDescription = description
            isFocusable = true
            if (click != null) setOnClickListener { click() }
        }

    private fun progress(label: String): View = ui.column().apply {
        gravity = Gravity.CENTER
        setPadding(ui.dp(16), ui.dp(30), ui.dp(16), ui.dp(30))
        addView(ProgressBar(activity).apply { indeterminateTintList = ColorStateList.valueOf(android.graphics.Color.BLACK) }, LinearLayout.LayoutParams(ui.dp(26), ui.dp(26)))
        addView(ui.text(label, 13f, Ui.MUTED).apply {
            setPadding(0, ui.dp(10), 0, 0)
            gravity = Gravity.CENTER
        })
    }

    private fun message(title: String, detail: String, retry: (() -> Unit)? = null): View = ui.column().apply {
        setPadding(ui.dp(16), ui.dp(20), ui.dp(16), ui.dp(20))
        addView(ui.text(title, 17f, bold = true))
        addView(ui.text(detail, 13f, Ui.MUTED).apply { setPadding(0, ui.dp(5), 0, 0) })
        if (retry != null) addView(action("Try again", "Try again", 14f, retry).apply {
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
        }, block(47))
    }

    private fun crest(imageAddress: String, name: String, size: Int, avatar: Boolean = false): FrameLayout = FrameLayout(activity).apply {
        layoutParams = LinearLayout.LayoutParams(ui.dp(size), ui.dp(size))
        clipToOutline = true
        val label = name.split(' ').firstOrNull { it.isNotBlank() }?.take(2)?.uppercase(Locale.US).orEmpty()
        val fallback = ui.text(label, if (size >= 40) 13f else 8f, if (size == 50) Ui.BG else Ui.MUTED, true).apply {
            gravity = Gravity.CENTER
        }
        addView(fallback, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        if (imageAddress.isNotBlank()) {
            val image = ImageView(activity).apply {
                scaleType = if (avatar) ImageView.ScaleType.CENTER_CROP else ImageView.ScaleType.FIT_CENTER
                val inset = if (avatar) 0 else ui.dp(if (size >= 40) 7 else 2)
                setPadding(inset, inset, inset, inset)
            }
            addView(image, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            fetchImage(imageAddress) { bitmap ->
                image.setImageBitmap(bitmap)
                fallback.visibility = View.GONE
            }
        }
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }

    private fun fetchImage(imageAddress: String, assign: (Bitmap) -> Unit) {
        val cached = images.get(imageAddress)
        if (cached != null) {
            assign(cached)
            return
        }
        if (!imageAddress.startsWith("https://")) return
        imageExecutor.execute {
            val bitmap = runCatching {
                val connection = URL(imageAddress).openConnection() as HttpsURLConnection
                try {
                    connection.connectTimeout = 5_000
                    connection.readTimeout = 5_000
                    connection.inputStream.use(BitmapFactory::decodeStream)
                } finally {
                    connection.disconnect()
                }
            }.getOrNull() ?: return@execute
            images.put(imageAddress, bitmap)
            activity.runOnUiThread { if (!activity.isDestroyed) assign(bitmap) }
        }
    }

    private fun <T> loadAsync(load: () -> T, apply: (Result<T>) -> Unit) {
        networkExecutor.execute {
            val result = runCatching(load)
            activity.runOnUiThread { if (!activity.isDestroyed) apply(result) }
        }
    }

    private fun prioritize(fixtures: List<Fixture>): List<Fixture> {
        val favorites = MatchData.leagues.map { it.id }
        val favorite = activity.favoriteLeague()
        val order = (listOf(favorite) + favorites).distinct()
        val leagueOrder = order.withIndex().associate { it.value to it.index }
        return fixtures.sortedWith(compareBy<Fixture>(
            { if (it.isLive) 0 else 1 },
            { leagueOrder[it.leagueId] ?: order.size },
            { it.timestamp }
        ))
    }

    private fun status(fixture: Fixture): String = when {
        fixture.isLive && fixture.statusShort == "HT" -> "HT"
        fixture.isLive -> fixture.elapsed?.let { "LIVE · $it′" } ?: "LIVE"
        fixture.isFinished -> fixture.statusShort
        fixture.statusShort in upcomingStatuses -> if (fixture.statusShort == "TBD") "TBD" else kickoff(fixture)
        else -> fixture.statusShort.ifBlank { "TBD" }
    }

    private fun kickoff(fixture: Fixture): String = if (fixture.timestamp > 0) {
        clockFormat.format(Instant.ofEpochSecond(fixture.timestamp).atZone(ZoneId.systemDefault()))
    } else "TBD"

    private fun matchDate(fixture: Fixture): String = if (fixture.timestamp > 0) {
        dayFormat.format(Instant.ofEpochSecond(fixture.timestamp).atZone(ZoneId.systemDefault()))
    } else "Date to be confirmed"

    private fun scoresList() = ListView(activity).apply {
        divider = null
        dividerHeight = 0
        clipToPadding = false
        isVerticalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_NEVER
        setSelector(android.R.color.transparent)
    }

    private fun block(height: Int, bottom: Int = 0) = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(height)).apply {
        bottomMargin = ui.dp(bottom)
    }

    private fun sharedCell(height: Int, end: Int = 0) = LinearLayout.LayoutParams(0, ui.dp(height), 1f).apply {
        marginEnd = ui.dp(end)
    }

    private fun TextView.condensed() {
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        letterSpacing = -0.02f
    }

    private class StaticAdapter(private val views: List<() -> View>) : BaseAdapter() {
        override fun getCount() = views.size
        override fun getItem(position: Int) = views[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun areAllItemsEnabled() = false
        override fun isEnabled(position: Int) = false
        override fun getView(position: Int, recycled: View?, parent: ViewGroup): View = views[position]()
    }

    private companion object {
        val upcomingStatuses = setOf("NS", "TBD")
        val dayFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)
        val clockFormat: DateTimeFormatter = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(Locale.US)
        val networkExecutor = Executors.newFixedThreadPool(3)
        val imageExecutor = Executors.newFixedThreadPool(6)
        val images = object : LruCache<String, Bitmap>(8 * 1024 * 1024) {
            override fun sizeOf(key: String, value: Bitmap) = value.byteCount
        }
    }
}

package com.dolphindash.game

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import java.util.Locale

class MainActivity : AppCompatActivity() {
    private enum class Tab(val title: String) {
        MATCHES("Matches"), COMPETITIONS("Competitions"), TACTICS("Tactics"),
        PRACTICE("Practice"), PROFILE("Profile"), PRIVACY("Privacy")
    }

    private val ui by lazy { Ui(this) }
    private val scores by lazy { ScoresScreens(this) }
    private val club by lazy { ClubScreens(this) }
    private val tactics by lazy { TacticsScreen(this) }
    private val preferences by lazy { getSharedPreferences("olimp_dash", MODE_PRIVATE) }
    private lateinit var screen: FrameLayout
    private lateinit var navigation: LinearLayout
    private var tab = Tab.MATCHES
    private var portrait = true

    override fun attachBaseContext(newBase: Context) {
        val english = Configuration(newBase.resources.configuration).apply {
            setLocale(Locale.ENGLISH)
        }
        super.attachBaseContext(newBase.createConfigurationContext(english))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedInstanceState?.getString("selected_tab")?.let { name ->
            tab = Tab.entries.firstOrNull { it.name == name } ?: Tab.MATCHES
        }
        portrait = resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE
        WindowCompat.setDecorFitsSystemWindows(window, false)
        enterImmersiveMode()
        val root = ui.column().apply { setBackgroundColor(Ui.BG) }
        screen = FrameLayout(this)
        root.addView(screen, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        navigation = ui.column()
        root.addView(navigation, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val keyboard = insets.getInsets(WindowInsetsCompat.Type.ime())
            view.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, keyboard.bottom))
            navigation.visibility = if (portrait && keyboard.bottom <= bars.bottom) View.VISIBLE else View.GONE
            insets
        }
        setContentView(root)
        ViewCompat.requestApplyInsets(root)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (tab == Tab.TACTICS && tactics.back()) return
                if (tab != Tab.MATCHES) select(Tab.MATCHES)
            }
        })
        refreshScreen()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) enterImmersiveMode()
    }

    private fun enterImmersiveMode() {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars())
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("selected_tab", tab.name)
        super.onSaveInstanceState(outState)
    }

    fun favoriteLeague(): Int = preferences.getInt("favorite_league", 39)

    fun setFavoriteLeague(id: Int) {
        preferences.edit().putInt("favorite_league", id).apply()
    }

    fun refreshScreen() {
        if (isFinishing || isDestroyed) return
        val view = if (portrait) when (tab) {
            Tab.MATCHES -> scores.matches()
            Tab.COMPETITIONS -> scores.competitions()
            Tab.TACTICS -> tactics.view()
            Tab.PRACTICE -> club.practice()
            Tab.PROFILE -> club.profile()
            Tab.PRIVACY -> return openPolicy()
        } else ui.rotatePrompt()
        screen.removeAllViews()
        screen.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        updateNavigation()
    }

    fun openPolicy() {
        startActivity(android.content.Intent(this, PolicyPaneActivity::class.java))
    }

    private fun select(selected: Tab) {
        if (selected == Tab.PRIVACY) return openPolicy()
        if (selected == tab) return
        val focused = currentFocus
        if (focused != null) {
            getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(focused.windowToken, 0)
            focused.clearFocus()
        }
        tab = selected
        refreshScreen()
    }

    private fun updateNavigation() {
        navigation.removeAllViews()
        navigation.setBackgroundColor(Ui.BG)
        navigation.addView(View(this).apply { setBackgroundColor(Ui.LINE) }, LinearLayout.LayoutParams(-1, ui.dp(1)))
        val bar = ui.row().apply { setPadding(ui.dp(5), 0, ui.dp(5), 0) }
        Tab.entries.forEach { item ->
            val active = item == tab
            val tint = if (active) Ui.RED else Ui.MUTED
            val button = ui.column().apply {
                gravity = Gravity.CENTER
                contentDescription = item.title
                isSelected = active
                isFocusable = true
                setOnClickListener { select(item) }
            }
            val tile = FrameLayout(this).apply {
                if (active) background = ui.rounded(0xff321c23.toInt(), 10)
                addView(TabIcon(item, tint), FrameLayout.LayoutParams(ui.dp(22), ui.dp(22), Gravity.CENTER))
            }
            button.addView(tile, LinearLayout.LayoutParams(ui.dp(43), ui.dp(29)))
            val caption = if (item == Tab.COMPETITIONS && resources.configuration.screenWidthDp < 420) "Leagues" else item.title
            val label = ui.text(caption, 10f, tint, active).apply {
                maxLines = 1
                setAutoSizeTextTypeUniformWithConfiguration(8, 10, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
                gravity = Gravity.CENTER
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            button.addView(label, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(3) })
            bar.addView(button, LinearLayout.LayoutParams(0, ui.dp(62), 1f))
        }
        navigation.addView(bar)
    }

    private inner class TabIcon(private val item: Tab, tint: Int) : View(this@MainActivity) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = tint
            style = Paint.Style.STROKE
            strokeWidth = 1.65f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        override fun onDraw(canvas: Canvas) {
            canvas.save()
            canvas.scale(width / 24f, height / 24f)
            when (item) {
                Tab.MATCHES -> {
                    canvas.drawRoundRect(2f, 4f, 22f, 20f, 3f, 3f, paint)
                    line(canvas, 12f, 4f, 12f, 20f)
                    canvas.drawCircle(12f, 12f, 3f, paint)
                    canvas.drawRect(2f, 9f, 5f, 15f, paint)
                    canvas.drawRect(19f, 9f, 22f, 15f, paint)
                }
                Tab.COMPETITIONS -> {
                    path(canvas, 7f, 4f, 17f, 4f, 17f, 10f, 15f, 14f, 12f, 15f, 9f, 14f, 7f, 10f, 7f, 4f)
                    path(canvas, 7f, 6f, 3f, 6f, 3f, 9f, 7f, 11f)
                    path(canvas, 17f, 6f, 21f, 6f, 21f, 9f, 17f, 11f)
                    line(canvas, 12f, 15f, 12f, 20f)
                    line(canvas, 8f, 20f, 16f, 20f)
                }
                Tab.TACTICS -> {
                    canvas.drawCircle(5.5f, 17.5f, 2.5f, paint)
                    canvas.drawCircle(12f, 11.5f, 2.5f, paint)
                    path(canvas, 15.5f, 8.5f, 21f, 3f, 16f, 3f)
                    line(canvas, 21f, 3f, 21f, 8f)
                    line(canvas, 15.5f, 18f, 20.5f, 13f)
                    line(canvas, 15.5f, 13f, 20.5f, 18f)
                }
                Tab.PRACTICE -> {
                    canvas.drawCircle(12f, 12f, 8.5f, paint)
                    canvas.drawCircle(12f, 12f, 4.5f, paint)
                    line(canvas, 12f, 12f, 21f, 3f)
                    path(canvas, 17f, 3f, 21f, 3f, 21f, 7f)
                }
                Tab.PRIVACY -> {
                    canvas.drawPath(Path().apply {
                        moveTo(12f, 2f)
                        lineTo(21f, 5.5f)
                        cubicTo(21f, 14f, 19f, 18f, 12f, 22f)
                        cubicTo(5f, 18f, 3f, 14f, 3f, 5.5f)
                        close()
                    }, paint)
                    path(canvas, 8f, 11.5f, 11f, 14.5f, 16f, 9f)
                }
                Tab.PROFILE -> {
                    canvas.drawCircle(12f, 7.5f, 3.5f, paint)
                    canvas.drawArc(4f, 13.5f, 20f, 26f, 180f, 180f, false, paint)
                }
            }
            canvas.restore()
        }

        private fun line(canvas: Canvas, x1: Float, y1: Float, x2: Float, y2: Float) {
            canvas.drawLine(x1, y1, x2, y2, paint)
        }

        private fun path(canvas: Canvas, vararg points: Float) {
            val shape = Path().apply {
                moveTo(points[0], points[1])
                for (index in 2 until points.size step 2) lineTo(points[index], points[index + 1])
            }
            canvas.drawPath(shape, paint)
        }
    }
}

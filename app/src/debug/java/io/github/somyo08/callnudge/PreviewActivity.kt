package io.github.somyo08.callnudge

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Bundle
import android.view.ContextThemeWrapper
import android.view.WindowInsetsController

/** The screens that the extra "screen" can name. Each sets the activity's content itself. */
private val screens: Map<String, (PreviewActivity) -> Unit> = mapOf(
    "main" to { it.showMain() },
    "people" to { previewPeople(it, it.variant ?: "everyone") },
    "history" to { previewHistory(it, it.variant ?: "normal") },
    "about" to { previewAbout(it) },
    "licences" to { previewLicences(it) },
    "widget" to { it.setContentView(widgetPreview(it, it.variant ?: "small", it.night, it.fontScale)) },
)

/**
 * Shows a screen in any state, for screenshots: with made-up facts, saving nothing and starting
 * nothing. The extras "night" and "fontScale" stand in for the phone's settings on every screen.
 * New extras sent to an open main screen change it before your eyes, with its motion.
 */
class PreviewActivity : Activity() {
    val variant get() = intent.getStringExtra("variant")
    val night get() = if (intent.hasExtra("night")) intent.getBooleanExtra("night", false) else null
    val fontScale get() = if (intent.hasExtra("fontScale")) intent.getFloatExtra("fontScale", 1f) else null
    private var main: MainScreen? = null
    /** The activity's own look with the wanted theme and text size; null until the extras are known. */
    private var styled: Context? = null

    override fun getResources(): Resources = styled?.resources ?: super.getResources()
    override fun getTheme(): Resources.Theme = styled?.theme ?: super.getTheme()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        show()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        fun look() = listOf(screen, night, fontScale)
        val before = look()
        setIntent(intent)
        val open = main
        if (open == null || look() != before) return show()
        open.raise(contrast())
        open.draw(mainState(), seen = true)
    }

    override fun onPause() {
        main?.still()
        Motion.finishAll()
        super.onPause()
    }

    private val screen get() = intent.getStringExtra("screen") ?: "main"
    private fun contrast() = intent.getBooleanExtra("contrast", raisedContrast(this))

    private fun show() {
        main?.still()
        main = null
        styled = ContextThemeWrapper(baseContext, R.style.Theme_CallNudge).apply {
            applyOverrideConfiguration(Configuration().apply {
                night?.let { uiMode = if (it) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO }
                this@PreviewActivity.fontScale?.let { fontScale = it }
            })
        }
        requireNotNull(screens[screen]) { "No screen \"$screen\", only ${screens.keys}" }(this)
        window.decorView.setBackgroundColor(getColor(R.color.page))
        val bars = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        window.insetsController?.setSystemBarsAppearance(if (resources.getBoolean(R.bool.dark_bar_icons)) bars else 0, bars)
    }

    fun showMain() {
        val new = MainScreen(this, taps)
        main = new
        drawEdgeToEdge()
        setContentView(new.root)
        new.raise(contrast())
        new.draw(mainState(), seen = false)
    }

    private fun mainState(): ScreenState {
        val facts = facts(choice("state", HeadlineState.READY))
        val style = choice("style", BuzzStyle.HARD)
        val callCode = intent.getStringExtra("missed")
        val log = if (callCode != null) listOf("Call answered or ended", "Band did not respond: $callCode", "Incoming call")
            else if (intent.getBooleanExtra("calls", true)) listOf("Call answered or ended", "Band buzzed 40 times", "Incoming call")
            else emptyList()
        return screenState(
            facts.copy(exempt = facts.exempt && !intent.getBooleanExtra("background", false)),
            style,
            wholeCall = intent.getBooleanExtra("wholeCall", true),
            rhythm = choice("rhythm", BuzzRhythm.ECO),
            call = lastCall(log.joinToString("\n") { "$CALL_TIME  $it" }),
            test = test(style),
            canAddWidget = intent.getBooleanExtra("addWidget", true),
            time = { it },
        )
    }

    private fun facts(state: HeadlineState): Facts {
        val refused = intent.getBooleanExtra("refused", false)
        val mode = choice("mode", when (state) {
            HeadlineState.NOBODY -> BuzzMode.ONLY_CHOSEN
            HeadlineState.NO_CALLER_ACCESS -> BuzzMode.ALL_EXCEPT_CHOSEN
            else -> BuzzMode.EVERYONE
        })
        val basic = when (intent.getStringExtra("missing")) {
            "phone" -> setOf(Access.PHONE)
            "nearby" -> setOf(Access.NEARBY)
            else -> setOf(Access.PHONE, Access.NEARBY)
        }
        return Facts(
            enabled = state != HeadlineState.SETUP && state != HeadlineState.OFF,
            missing = when (state) {
                HeadlineState.SETUP, HeadlineState.PERMISSION -> basic
                HeadlineState.NO_CALLER_ACCESS -> setOf(Access.CALL_LOG, Access.CONTACTS)
                else -> emptySet()
            },
            startBlocked = state == HeadlineState.NOT_RUNNING,
            bluetoothOn = state != HeadlineState.BLUETOOTH_OFF,
            paired = state != HeadlineState.NOT_PAIRED,
            simCount = if (state == HeadlineState.NO_SIM) 0 else 1,
            mode = mode,
            chosen = intent.getIntExtra("chosen", if (state == HeadlineState.NOBODY) 0 else 3),
            restricted = state == HeadlineState.RESTRICTED,
            exempt = state != HeadlineState.NOT_EXEMPT,
            basicRefused = refused,
            callersRefused = refused,
            retry = choice("retry", Retry.NONE),
        )
    }

    private fun test(style: BuzzStyle): TestRow {
        fun ended(pulses: Int, error: String?) =
            testRow(style, null, TestEnd(pulses, error, callActive = false, bluetoothOff = false, style, at = System.nanoTime()))
        return when (val test = intent.getStringExtra("test") ?: "idle") {
            "idle" -> testRow(style, null, null)
            "running" -> testRow(style, 0, null)
            "slow" -> testRow(style, SLOW_TEST_MILLIS, null)
            "accepted" -> ended(33, null)
            "failed" -> ended(0, intent.getStringExtra("code") ?: "NO_LINK")
            "stopped" -> ended(0, null)
            else -> error("No test state \"$test\"")
        }
    }

    private inline fun <reified T : Enum<T>> choice(name: String, usual: T): T =
        intent.getStringExtra(name)?.let { enumValueOf<T>(it.uppercase()) } ?: usual

    /** Taps show their touch and motion, and change nothing else. */
    private val taps = object : MainScreen.Taps {
        override fun main(on: Boolean) = Unit
        override fun headline(action: HeadlineAction) = Unit
        override fun strength(style: BuzzStyle) { main?.play(style) }
        override fun tryIt() = Unit
        override fun wholeCall(on: Boolean) = Unit
        override fun background() = Unit
        override fun people() = Unit
        override fun history() = Unit
        override fun addWidget() = Unit
        override fun about() = Unit
    }

    private companion object { const val CALL_TIME = "14:02" }
}

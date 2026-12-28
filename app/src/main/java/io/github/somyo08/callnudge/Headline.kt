package io.github.somyo08.callnudge

/** What Android has to allow. Notifications are left out: refusing them blocks nothing. */
enum class Access { PHONE, NEARBY, CALL_LOG, CONTACTS }

/** "Check again" and "Try again": untouched, at work, or tried without a change. */
enum class Retry { NONE, CHECKING, FAILED }

/** Everything the headline and the widget depend on. A null [paired] or [simCount] is unknown, which is not a fault. */
data class Facts(
    val enabled: Boolean,
    val missing: Set<Access>,
    val startBlocked: Boolean,
    val bluetoothOn: Boolean,
    val paired: Boolean?,
    val simCount: Int?,
    val mode: BuzzMode,
    val chosen: Int,
    val restricted: Boolean,
    val exempt: Boolean,
    /** Android no longer asks for Phone or Nearby devices. */
    val basicRefused: Boolean = false,
    /** Android no longer asks for Call logs or Contacts. */
    val callersRefused: Boolean = false,
    val retry: Retry = Retry.NONE,
) {
    val ready get() = Access.PHONE !in missing && Access.NEARBY !in missing
    val callersVisible get() = Access.CALL_LOG !in missing && Access.CONTACTS !in missing
}

/** In order: the first that applies is shown. [alert] shows the alert icon. */
enum class HeadlineState(val alert: Boolean) {
    SETUP(false), PERMISSION(true), OFF(false), NOT_RUNNING(true), BLUETOOTH_OFF(true), NOT_PAIRED(true), NO_SIM(true),
    NOBODY(true), RESTRICTED(true), NO_CALLER_ACCESS(false), NOT_EXEMPT(false), READY(false),
}

/** What the headline's button does. */
enum class HeadlineAction {
    /** The same as the main switch. */
    TURN_ON,
    ASK_ACCESS, START, TURN_ON_BLUETOOTH, CHECK_PAIRED,
    /** Opens People. For callers' access too: that screen asks at once. */
    PEOPLE,
    APP_SETTINGS, ASK_EXEMPTION,
}

data class HeadlineButton(val words: Phrase, val action: HeadlineAction)

data class Headline(val state: HeadlineState, val title: Phrase, val line: Phrase, val button: HeadlineButton? = null) {
    /** The row "Keep working in the background" is there when this is false and the exemption is missing. */
    val offersExemption get() = state == HeadlineState.NOT_EXEMPT
}

fun headline(facts: Facts): Headline = with(facts) {
    val state = headlineState(this)
    fun show(title: Int, line: Phrase, button: Int? = null, action: HeadlineAction? = null) =
        Headline(state, say(title), line, if (button != null && action != null) HeadlineButton(say(button), action) else null)
    fun retrying(button: Int) = if (retry == Retry.CHECKING) R.string.checking else button
    fun retried(line: Int, still: Int) = say(if (retry == Retry.FAILED) still else line)
    when (state) {
        HeadlineState.SETUP ->
            if (basicRefused) show(R.string.setup_title, refusedLine(missingBasic()), R.string.open_settings, HeadlineAction.APP_SETTINGS)
            else show(R.string.setup_title, say(R.string.setup_line, missingBasic(), purpose()), R.string.setup_button, HeadlineAction.TURN_ON)
        HeadlineState.PERMISSION ->
            if (basicRefused) show(R.string.permission_title, refusedLine(missingBasic()), R.string.open_settings, HeadlineAction.APP_SETTINGS)
            else show(R.string.permission_title, say(R.string.permission_line, missingBasic(), purpose()), R.string.allow_access, HeadlineAction.ASK_ACCESS)
        HeadlineState.OFF -> show(R.string.off_title, say(R.string.off_line))
        HeadlineState.NOT_RUNNING -> show(R.string.not_running_title,
            retried(R.string.not_running_line, R.string.not_running_still), retrying(R.string.try_again), HeadlineAction.START)
        HeadlineState.BLUETOOTH_OFF -> show(R.string.bluetooth_off_title, say(R.string.bluetooth_off_line),
            R.string.bluetooth_off_button, HeadlineAction.TURN_ON_BLUETOOTH)
        HeadlineState.NOT_PAIRED -> show(R.string.not_paired_title,
            retried(R.string.not_paired_line, R.string.not_paired_still), retrying(R.string.check_again), HeadlineAction.CHECK_PAIRED)
        HeadlineState.NO_SIM -> show(R.string.no_sim_title, say(R.string.no_sim_line))
        HeadlineState.NOBODY -> show(R.string.nobody_title, say(R.string.nobody_line), R.string.nobody_button, HeadlineAction.PEOPLE)
        HeadlineState.RESTRICTED -> show(R.string.restricted_title, say(R.string.restricted_line), R.string.open_settings, HeadlineAction.APP_SETTINGS)
        HeadlineState.NO_CALLER_ACCESS ->
            if (callersRefused) show(R.string.no_caller_access_title, refusedLine(missingCallers(missing)), R.string.open_settings, HeadlineAction.APP_SETTINGS)
            else show(R.string.no_caller_access_title, say(R.string.no_caller_access_line), R.string.allow_access, HeadlineAction.PEOPLE)
        HeadlineState.NOT_EXEMPT -> show(R.string.ready_title, say(R.string.not_exempt_line), R.string.not_exempt_button, HeadlineAction.ASK_EXEMPTION)
        HeadlineState.READY -> show(R.string.ready_title, readyLine())
    }
}

private fun headlineState(facts: Facts): HeadlineState = with(facts) {
    val list = mode != BuzzMode.EVERYONE
    when {
        !ready && !enabled -> HeadlineState.SETUP
        !ready -> HeadlineState.PERMISSION
        !enabled -> HeadlineState.OFF
        startBlocked -> HeadlineState.NOT_RUNNING
        !bluetoothOn -> HeadlineState.BLUETOOTH_OFF
        paired == false -> HeadlineState.NOT_PAIRED
        simCount == 0 -> HeadlineState.NO_SIM
        mode == BuzzMode.ONLY_CHOSEN && callersVisible && chosen == 0 -> HeadlineState.NOBODY
        restricted -> HeadlineState.RESTRICTED
        list && !callersVisible -> HeadlineState.NO_CALLER_ACCESS
        !exempt -> HeadlineState.NOT_EXEMPT
        else -> HeadlineState.READY
    }
}

/** "Allow Phone in Android's settings, under Permissions.", once Android no longer asks. */
private fun refusedLine(missing: Phrase) = say(R.string.refused_line, missing)

/** The names Android shows for what is missing to see who is calling. */
fun missingCallers(missing: Set<Access>): Phrase = pair(
    say(R.string.access_call_log).takeIf { Access.CALL_LOG in missing },
    say(R.string.access_contacts).takeIf { Access.CONTACTS in missing },
)

private fun Facts.missingBasic() = pair(
    say(R.string.access_phone).takeIf { Access.PHONE in missing },
    say(R.string.access_nearby).takeIf { Access.NEARBY in missing },
)

private fun Facts.purpose() = pair(
    say(R.string.purpose_phone).takeIf { Access.PHONE in missing },
    say(R.string.purpose_nearby).takeIf { Access.NEARBY in missing },
)

private fun pair(first: Phrase?, second: Phrase?): Phrase =
    if (first != null && second != null) say(R.string.pair_and, first, second) else first ?: second ?: Phrase.Raw("")

private fun Facts.readyLine() = when (mode) {
    BuzzMode.EVERYONE -> say(R.string.ready_everyone)
    BuzzMode.ONLY_CHOSEN -> if (chosen == 1) say(R.string.ready_only_one) else say(R.string.ready_only_many, chosen)
    BuzzMode.ALL_EXCEPT_CHOSEN -> when (chosen) {
        0 -> say(R.string.ready_except_none)
        1 -> say(R.string.ready_except_one)
        else -> say(R.string.ready_except_many, chosen)
    }
}

enum class WidgetTap { OPEN_APP, TURN_ON, TURN_OFF, BLUETOOTH_SETTINGS }

/**
 * What the widget shows. [tap] is what the small one does, and what the wide one does while there is
 * an [alert]; otherwise the wide one has a switch and opens the app anywhere else.
 */
data class WidgetState(
    val on: Boolean,
    val alert: Boolean,
    val text: Phrase,
    /** The longer words, for where they fit: with the strength, or what is missing. */
    val longText: Phrase,
    val tap: WidgetTap,
    val smallDescription: Phrase,
    val wideDescription: Phrase,
)

fun widgetState(headline: Headline, style: BuzzStyle): WidgetState {
    fun alert(words: Int, longWords: Int = words, tap: WidgetTap = WidgetTap.OPEN_APP): WidgetState {
        fun spoken(words: Int) =
            say(if (tap == WidgetTap.BLUETOOTH_SETTINGS) R.string.widget_say_opens_bluetooth else R.string.widget_say_opens_app, say(words))
        return WidgetState(on = false, alert = true, say(words), say(longWords), tap, spoken(words), spoken(longWords))
    }
    return when (headline.state) {
        HeadlineState.SETUP, HeadlineState.PERMISSION -> alert(R.string.widget_setup, R.string.widget_permission)
        HeadlineState.NOT_RUNNING -> alert(R.string.widget_not_running)
        HeadlineState.BLUETOOTH_OFF -> alert(R.string.widget_bluetooth_off, tap = WidgetTap.BLUETOOTH_SETTINGS)
        HeadlineState.NOT_PAIRED -> alert(R.string.widget_not_paired)
        HeadlineState.NO_SIM -> alert(R.string.widget_no_sim)
        HeadlineState.NOBODY -> alert(R.string.widget_nobody)
        HeadlineState.RESTRICTED -> alert(R.string.widget_restricted)
        HeadlineState.OFF -> WidgetState(on = false, alert = false, say(R.string.widget_off), say(R.string.widget_off), WidgetTap.TURN_ON,
            say(R.string.widget_say_off), say(R.string.widget_say_opens_app, say(R.string.widget_off)))
        HeadlineState.NO_CALLER_ACCESS, HeadlineState.NOT_EXEMPT, HeadlineState.READY ->
            WidgetState(on = true, alert = false, say(R.string.widget_on), say(R.string.widget_on_strength, style.label), WidgetTap.TURN_OFF,
                say(R.string.widget_say_on),
                say(R.string.widget_say_opens_app, say(R.string.words_and_time, say(R.string.widget_on), style.label)))
    }
}

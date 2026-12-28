package io.github.somyo08.callnudge

import android.content.Context

/** Words chosen without a Context, so that unit tests can check the choice. */
sealed interface Phrase {
    /** From strings.xml. An argument may be a phrase itself. */
    data class Res(val id: Int, val args: List<Any> = emptyList()) : Phrase
    /** Shown as it is, such as a saved log line this version does not know. */
    data class Raw(val text: String) : Phrase

    fun text(c: Context): String = when (this) {
        is Raw -> text
        is Res ->
            if (args.isEmpty()) c.getString(id)
            else c.getString(id, *args.map { if (it is Phrase) it.text(c) else it }.toTypedArray())
    }
}

fun say(id: Int, vararg args: Any): Phrase = Phrase.Res(id, args.toList())

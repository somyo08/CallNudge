package io.github.somyo08.callnudge

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** Reads strings.xml, so that tests can compare the words a person sees. */
object English {
    private val strings: Map<String, String> = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        .parse(File("src/main/res/values/strings.xml")).getElementsByTagName("string").let { nodes ->
            (0 until nodes.length).associate { i ->
                nodes.item(i).attributes.getNamedItem("name").nodeValue to nodes.item(i).textContent.replace("\\'", "'")
            }
        }
    private val names = R.string::class.java.fields.associate { it.getInt(null) to it.name }

    fun of(phrase: Phrase): String = when (phrase) {
        is Phrase.Raw -> phrase.text
        is Phrase.Res -> strings.getValue(names.getValue(phrase.id)).let { words ->
            if (phrase.args.isEmpty()) words
            else words.format(*phrase.args.map { if (it is Phrase) of(it) else it }.toTypedArray())
        }
    }
}

val Phrase.english get() = English.of(this)

package io.github.somyo08.callnudge

/** A paragraph of the licences, or a heading between them. */
data class LicencePart(val words: String, val heading: Boolean = false)

private val HEADING = Regex("={2,3} (.+?)( ={2,3})?")
private val COMMENT = Regex("^\\s*(/\\*|\\*/|\\*(?=\\s|$))")

/**
 * The paragraphs of licences.txt, for a screen of any width. The file is wrapped at about 75
 * characters, so a line break stays only where the next word would still have fitted: there it was meant.
 */
fun licenceParts(text: String): List<LicencePart> {
    val parts = mutableListOf<LicencePart>()
    val paragraph = StringBuilder()
    var width = 0
    fun close() {
        if (paragraph.isNotEmpty()) parts += LicencePart(paragraph.toString())
        paragraph.clear()
    }
    for (raw in text.lines()) {
        val line = raw.replace(COMMENT, "").trim()
        val heading = HEADING.matchEntire(line)
        when {
            line.isEmpty() -> close()
            heading != null -> { close(); parts += LicencePart(heading.groupValues[1], heading = true) }
            else -> {
                val wrapped = width + 1 + line.substringBefore(' ').length >= NARROWEST_WRAP && !line.startsWith("http")
                if (paragraph.isNotEmpty()) paragraph.append(if (wrapped) ' ' else '\n')
                paragraph.append(line)
            }
        }
        width = raw.trimEnd().length
    }
    close()
    return parts
}

private const val NARROWEST_WRAP = 68

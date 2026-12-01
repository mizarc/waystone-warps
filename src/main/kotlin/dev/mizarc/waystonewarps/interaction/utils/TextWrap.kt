package dev.mizarc.waystonewarps.interaction.utils

/**
 * Splits text into lines of at most [maxChars] characters, breaking only between words. A single word longer
 * than the limit stays on a line of its own. Used so item lore doesn't run off the edge of the screen.
 */
fun wrapText(text: String, maxChars: Int): List<String> {
    val lines = mutableListOf<String>()
    var current = StringBuilder()
    for (word in text.split(' ').filter { it.isNotEmpty() }) {
        if (current.isNotEmpty() && current.length + 1 + word.length > maxChars) {
            lines.add(current.toString())
            current = StringBuilder()
        }
        if (current.isNotEmpty()) current.append(' ')
        current.append(word)
    }
    if (current.isNotEmpty()) lines.add(current.toString())
    return lines
}

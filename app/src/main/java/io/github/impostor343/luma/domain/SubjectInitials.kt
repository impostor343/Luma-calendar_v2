package io.github.impostor343.luma.domain

import io.github.impostor343.luma.data.db.SubjectEntity
import java.util.Locale

/**
 * Generates and resolves short subject initials (e.g. "Operating Systems" -> "OS",
 * "Data Structures and Algorithms" -> "DSA") with full support for custom user input.
 */
object SubjectInitials {

    private val STOP_WORDS = setOf(
        "of", "and", "in", "for", "to", "the", "a", "an", "with", "on", "by", "at"
    )

    /**
     * Auto-detects initials from a subject or title name:
     * - If the input is already a short 1..4 char alphanumeric token (e.g. "OS", "DBMS"), returns it uppercased.
     * - For multi-word names, takes the first letter of each significant word (up to 4 letters).
     * - For single-word names, takes the first letter (or first 2 letters if >= 2 chars? Wait: keeps clean 1..2 char form).
     */
    fun autoInitials(rawName: String): String {
        val cleaned = rawName.trim()
        if (cleaned.isEmpty()) return "?"

        val tokens = cleaned
            .split(Regex("[\\s&/\\-:,()]+"))
            .map { it.trim().filter { ch -> ch.isLetterOrDigit() } }
            .filter { it.isNotEmpty() }

        if (tokens.isEmpty()) return cleaned.take(2).uppercase(Locale.US)

        if (tokens.size == 1) {
            val single = tokens.first()
            // Preserve short acronyms like "OS", "AI", "DBMS", "C++"; otherwise take first letter(s)
            if (single.length <= 4 && single == single.uppercase(Locale.US)) {
                return single
            }
            return single.take(1).uppercase(Locale.US)
        }

        val significant = tokens.filter { it.lowercase(Locale.US) !in STOP_WORDS }
        val source = significant.ifEmpty { tokens }
        return source
            .take(4)
            .joinToString("") { it.first().uppercaseChar().toString() }
    }

    /** Resolves custom initials when provided, falling back to auto-detected initials. */
    fun resolve(name: String, customInitials: String?): String {
        val custom = customInitials?.trim()?.uppercase(Locale.US).orEmpty()
        return if (custom.isNotEmpty()) custom.take(5) else autoInitials(name)
    }

    /** Resolves initials for a [SubjectEntity]. */
    fun resolve(subject: SubjectEntity): String = resolve(subject.name, subject.initials)

    /** Resolves initials for an event/exam, preferring linked subject initials if available. */
    fun resolveForEvent(title: String, linkedSubject: SubjectEntity?): String {
        if (linkedSubject != null) return resolve(linkedSubject)
        return autoInitials(title)
    }
}

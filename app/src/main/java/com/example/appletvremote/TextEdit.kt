package com.example.appletvremote

/**
 * One edit of the text panel, expressed as the smallest operation the RTI
 * channel can carry.
 *
 * Typing appends a suffix, which is exactly what `insertionText` does. Anything
 * else — backspace, a selection replaced by typing, a paste, IME composition —
 * is sent as a whole-field replacement, because the archive used by this app
 * has no tested backspace primitive and a clear followed by an insert always
 * produces the right result.
 */
sealed interface TextEdit {

    /** Append [text] at the cursor. */
    data class Insert(val text: String) : TextEdit

    /** Assert the whole field as [text]. */
    data class Replace(val text: String) : TextEdit

    companion object {
        /** The edit that turns [old] into [new], or null when nothing changed. */
        fun between(old: String, new: String): TextEdit? = when {
            old == new -> null
            new.startsWith(old) -> new.substring(old.length)
                .takeIf { it.isNotEmpty() }
                ?.let(::Insert)

            else -> Replace(new)
        }
    }
}

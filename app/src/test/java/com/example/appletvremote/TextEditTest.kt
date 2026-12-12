package com.example.appletvremote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** How a local keystroke maps onto an RTI operation. */
class TextEditTest {

    @Test
    fun typingACharacterIsAnInsertion() {
        assertEquals(TextEdit.Insert("a"), TextEdit.between("", "a"))
        assertEquals(TextEdit.Insert("bc"), TextEdit.between("a", "abc"))
    }

    @Test
    fun backspaceReplacesTheField() {
        // The RTI archive used by the app has no tested backspace primitive,
        // so a deletion is a clear followed by the remaining text.
        assertEquals(TextEdit.Replace("ab"), TextEdit.between("abc", "ab"))
        assertEquals(TextEdit.Replace(""), TextEdit.between("a", ""))
    }

    @Test
    fun editingInTheMiddleReplacesTheField() {
        assertEquals(TextEdit.Replace("aXc"), TextEdit.between("abc", "aXc"))
        assertEquals(TextEdit.Replace("ab"), TextEdit.between("acb", "ab"))
    }

    @Test
    fun anUnchangedDraftSendsNothing() {
        assertNull(TextEdit.between("abc", "abc"))
    }

    @Test
    fun aPastedSuffixIsAnInsertion() {
        assertEquals(TextEdit.Insert(" world"), TextEdit.between("hello", "hello world"))
        assertTrue(TextEdit.between("hello", "hallo") is TextEdit.Replace)
    }
}

package app.lattice.data

import kotlinx.serialization.json.*
import org.junit.Test
import org.junit.Assert.*

class FormRulesTest {
    private fun field(json: String) = wireJson.parseToJsonElement(json).o()
    @Test fun conditionalEqAndNeqAreDistinct() {
        val answers = mapOf("a" to "x".j())
        assertTrue(FormRules.active(field("""{"when":[{"key":"a","op":"eq","value":"x"}]}"""),answers))
        assertFalse(FormRules.active(field("""{"when":[{"key":"a","op":"neq","value":"x"}]}"""),answers))
        assertTrue(FormRules.active(field("""{"when":[{"key":"a","op":"neq","value":"y"}]}"""),answers))
    }
    @Test fun validatesNumbersAndLimits() {
        val f = field("""{"type":"integer","required":true,"minimum":2,"maximum":4}""")
        assertFalse(FormRules.valid(f,null)); assertFalse(FormRules.valid(f,JsonPrimitive(1)))
        assertTrue(FormRules.valid(f,JsonPrimitive(3))); assertFalse(FormRules.valid(f,JsonPrimitive(3.2)))
        assertFalse(FormRules.valid(f,JsonPrimitive(5)))
    }
    @Test fun enforcesOptionMembershipAndMultiselectBounds() {
        val f = field("""{"type":"multiselect","minItems":1,"maxItems":2,"options":[{"value":"a"},{"value":"b"}]}""")
        assertTrue(FormRules.valid(f,JsonArray(listOf("a".j()))))
        assertFalse(FormRules.valid(f,JsonArray(listOf("c".j()))))
        assertFalse(FormRules.valid(f,JsonArray(listOf("a".j(),"a".j()))))
    }
    @Test fun hiddenDoesNotMeanUnconditional() {
        val f = field("""{"type":"string","hidden":true}""")
        assertTrue(FormRules.active(f,emptyMap())); assertFalse(FormRules.visible(f,emptyMap()))
    }
}

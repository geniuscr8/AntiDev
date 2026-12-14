package ai.antigem.data.prompts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Saved prompts: placeholder expansion and the picker's search. */
class PromptLibraryTest {

    @Test
    fun fillsKnownPlaceholdersAndLeavesTheRestVisible() {
        val body = "On {{branch}} in {{project}} ({{date}}), look at {{selection}}."
        val out = PromptLibrary.expand(
            body,
            mapOf("branch" to "main", "project" to "/repo", "date" to "2026-12-14")
        )
        assertEquals("On main in /repo (2026-12-14), look at {{selection}}.", out)
    }

    @Test
    fun spacingInsideTheBracesIsFine() {
        assertEquals("main", PromptLibrary.expand("{{ branch }}", mapOf("branch" to "main")))
    }

    @Test
    fun blankValuesStayVisible() {
        assertEquals("{{file}}", PromptLibrary.expand("{{file}}", mapOf("file" to " ")))
        assertEquals("{{file}}", PromptLibrary.expand("{{file}}", emptyMap()))
    }

    @Test
    fun unknownNamesAreNotTouched() {
        assertEquals("{{what}}", PromptLibrary.expand("{{what}}", mapOf("what" to "")))
    }

    @Test
    fun searchLooksAtTitleBodyAndTags() {
        val prompt = SavedPrompt(title = "Review the staged changes", body = "Check {{diff}} first", tags = listOf("git", "review"))
        assertTrue(prompt.matches(""))
        assertTrue(prompt.matches("staged"))
        assertTrue(prompt.matches("diff"))
        assertTrue(prompt.matches("git"))
        assertFalse(prompt.matches("deploy"))
    }
}

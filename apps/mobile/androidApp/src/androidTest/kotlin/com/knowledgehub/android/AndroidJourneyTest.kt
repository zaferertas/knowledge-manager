package com.knowledgehub.android

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.UUID
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AndroidJourneyTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test
    fun coreJourneyAgainstHttpsFixture() {
        assumeTrue(BuildConfig.API_ORIGIN == "https://127.0.0.1:3443")
        val email = "android-${UUID.randomUUID()}@example.test"
        val password = "synthetic-password-for-smoke"
        ActivityScenario.launch(MainActivity::class.java).use { activity ->
            click("Create account")
            input("Email", email)
            input("Password", password)
            click("Register")
            click("New note")
            input("Title", "Field station")
            input("Body", "The field station uses a yellow radio.")
            activity.recreate()
            click("Save note")
            waitForIndexing()
            click("Reindex note")
            waitForIndexing()
            click("Back")

            click("Manage tags")
            input("Tag name", "travel")
            click("Create tag")
            click("Rename travel")
            compose.onNode(hasText("Tag name")).performTextClearance()
            input("Tag name", "fieldwork")
            click("Save tag name")
            shown("Delete fieldwork")
            click("Back")
            click("Field station")
            click("Assign tags")
            click("fieldwork")
            click("Save tags")
            shown("fieldwork")
            click("Back")
            click("All tags")
            click("fieldwork")
            shown("Field station")

            click("Ask your notes")
            input("Question", "How is the weather?")
            click("Ask")
            shown("The AI service is unavailable. Try again.")
            compose.onNode(hasText("Question")).performTextClearance()
            input("Question", "What is the wind speed?")
            click("Ask")
            shown("There isn’t enough evidence in your indexed notes.")
            compose.onNode(hasText("Question")).performTextClearance()
            input("Question", "What color is the radio?")
            click("Ask")
            click("Open source: Field station")
            shown("The field station uses a yellow radio.")
            click("Edit note")
            compose.onNode(hasText("Title")).performTextClearance()
            input("Title", "Updated field station")
            click("Save note")
            shown("Updated field station")
        }

        // Closing the activity disposes its ViewModel. The next one must restore the encrypted cookie.
        ActivityScenario.launch(MainActivity::class.java).use {
            click("Updated field station")
            click("Delete note")
            click("Delete")
            shown("No notes yet.")
            click("Manage tags")
            click("Delete fieldwork")
            click("Delete")
            shown("No tags yet.")
            click("Back")
            click("Sign out")
            shown("Create account")
            input("Email", email)
            input("Password", password)
            click("Sign in")
            shown("No notes yet.")
            click("Sign out")
        }
    }

    private fun waitForIndexing() {
        waitFor("Indexing pending", "Ready for Ask")
        repeat(16) {
            if (present("Ready for Ask")) return
            click("Refresh status")
            Thread.sleep(250)
        }
        shown("Ready for Ask")
    }

    private fun present(label: String) = compose.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty()

    private fun waitFor(vararg labels: String) {
        compose.waitUntil(20_000) { labels.any(::present) }
    }

    private fun shown(label: String) {
        waitFor(label)
        compose.onNodeWithText(label).assertIsDisplayed()
    }

    private fun click(label: String) {
        val button = hasText(label) and hasClickAction() and isEnabled()
        compose.waitUntil(20_000) { compose.onAllNodes(button).fetchSemanticsNodes().size == 1 }
        val node = compose.onNode(button)
        if (runCatching { node.assertIsDisplayed() }.isFailure) node.performScrollTo()
        node.performClick()
    }

    private fun input(label: String, value: String) {
        waitFor(label)
        val node = compose.onNode(hasText(label))
        if (runCatching { node.assertIsDisplayed() }.isFailure) node.performScrollTo()
        node.performTextInput(value)
    }
}

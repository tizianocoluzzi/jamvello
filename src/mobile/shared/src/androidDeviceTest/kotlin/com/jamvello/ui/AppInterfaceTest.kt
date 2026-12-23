package com.jamvello.ui

import android.Manifest
import android.accessibilityservice.AccessibilityService
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import com.jamvello.App
import com.jamvello.AppContainer
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Walks through the whole app with sample data and checks that every page is displayed. */
class AppInterfaceTest {

    @get:Rule(order = 0)
    val permissions: GrantPermissionRule = GrantPermissionRule.grant(
        Manifest.permission.ACCESS_COARSE_LOCATION,
        Manifest.permission.ACCESS_FINE_LOCATION,
    )

    @get:Rule(order = 1)
    val compose = createComposeRule()

    @Before
    fun openApp() {
        val container = AppContainer()
        compose.setContent { App(container) }
    }

    private fun text(text: String) = compose.onNodeWithText(text)
    private fun described(description: String) = compose.onNodeWithContentDescription(description)
    private fun tab(label: String) =
        compose.onNode(hasText(label) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))

    private fun logIn() {
        described("Email").performScrollTo().performTextInput("elena@example.com")
        described("Password").performScrollTo().performTextInput("test")
        text("Log in").performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("San Lorenzo")).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun openFromYou(row: String) {
        logIn()
        tab("You").performClick()
        text(row).performScrollTo().performClick()
    }

    @Test
    fun loginAsksForMissingFieldsThenOpensNearby() {
        text("Jamvello").assertIsDisplayed()
        text("Log in").performScrollTo().performClick()
        text("Enter your email").assertExists()

        logIn()
        tab("Nearby").assertIsSelected()
    }

    @Test
    fun nearbyShowsNeighboursAndMostRecentSong() {
        logIn()
        text("6 people in earshot").assertIsDisplayed()
        text("Visible").assertIsDisplayed()
        for (name in listOf("Davide", "Giulia", "Amina", "Sara", "Teo", "Luca")) text(name).assertExists()
        text("Marea bassa").assertIsDisplayed()
        text("Nilo Farina, playing for Giulia").assertIsDisplayed()
        text("Suggest a song").assertIsDisplayed()
    }

    @Test
    fun pickingANeighbourUpdatesTheSheetAndListenAlongOpensListening() {
        logIn()
        described("Amina, playing Glasshouse").performClick()
        text("Paper Ferns, playing for Amina").assertIsDisplayed()

        text("Listen along").performClick()
        tab("Listening").assertIsSelected()
        text("Glasshouse").assertIsDisplayed()
    }

    @Test
    fun suggestingASongConfirmsIt() {
        logIn()
        text("Suggest a song").performClick()
        text("Suggest a song to Giulia").assertIsDisplayed()
        text("Tetti").performClick()
        text("Tetti suggested to Giulia").assertIsDisplayed()
    }

    @Test
    fun listeningShowsThePlayerAndItsControlsWork() {
        logIn()
        tab("Listening").performClick()
        text("2 neighbours are listening along").assertIsDisplayed()
        text("Marea bassa").assertIsDisplayed()
        text("1:34").assertIsDisplayed()
        text("3:46").assertIsDisplayed()

        described("Pause").performClick()
        described("Play").assertIsDisplayed()
        described("Save song").performClick()
        described("Remove from saved songs").assertIsDisplayed()
        text("Neighbours can add songs").assertIsOn().performClick()
        text("Neighbours can add songs").assertIsOff()

        described("Next song").performClick()
        text("Ada Conti").assertIsDisplayed()

        described("Open queue").performClick()
        text("Queue").assertIsDisplayed()
        text("Glasshouse").performClick()
        text("Paper Ferns").assertIsDisplayed()

        described("Close player").performClick()
        tab("Nearby").assertIsSelected()
    }

    @Test
    fun exploreShowsDistrictsAndSearches() {
        logIn()
        tab("Explore").performClick()
        for (name in listOf("San Lorenzo", "Pigneto", "Testaccio", "Ostia")) text(name).assertExists()

        described("Search songs, artists or places").performTextInput("tet")
        text("Ada Conti").assertIsDisplayed()
        described("Search songs, artists or places").performTextInput("xyz")
        text("Nothing found", substring = true).assertIsDisplayed()
    }

    private fun text(text: String, substring: Boolean) = compose.onNodeWithText(text, substring = substring)

    @Test
    fun youShowsLibraryAndSharingControlsVisibility() {
        logIn()
        tab("You").performClick()
        text("Elena Ricci").assertIsDisplayed()
        text("8 saved, 2 shared with friends").assertExists()
        text("14 friends, 3 in earshot now").assertExists()
        text("Hide me near home").performScrollTo().assertIsOn()

        text("Share what I'm playing").performScrollTo().assertIsOn().performClick()
        text("Share what I'm playing").assertIsOff()
        tab("Nearby").performClick()
        text("Hidden").assertIsDisplayed()
    }

    @Test
    fun playlistsOpenAndPlay() {
        openFromYou("Playlists")
        text("Low tide").performClick()
        text("3 songs, shared with friends").assertIsDisplayed()
        text("Salt").performClick()
        tab("Listening").assertIsSelected()
        text("Low Tide Club").assertIsDisplayed()
    }

    @Test
    fun emptyPlaylistSaysSo() {
        openFromYou("Playlists")
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Walking to Sapienza"))
        text("Walking to Sapienza").performClick()
        text("This playlist has no songs yet.").assertIsDisplayed()
    }

    @Test
    fun friendsAreListedAndBackReturnsToYou() {
        openFromYou("Friends")
        text("In earshot").assertIsDisplayed()
        text("Amina").assertIsDisplayed()
        text("29 m").assertIsDisplayed()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Viola"))
        text("Viola").assertIsDisplayed()

        described("Back").performClick()
        text("Elena Ricci").assertIsDisplayed()
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasText("6 people in earshot")).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun friendProfileShowsMusicAndPlaylists() {
        openFromYou("Friends")
        text("Sara").performClick()
        text("In earshot, 34 m away").assertIsDisplayed()
        text("Slow tram").assertIsDisplayed()
        text("After class").assertIsDisplayed()

        text("Line 19").performClick()
        text("3 songs").assertIsDisplayed()
        described("Back").performClick()

        text("Listen along").performClick()
        tab("Listening").assertIsSelected()
        text("Linea 19").assertIsDisplayed()
    }

    @Test
    fun privateFriendProfileHidesMusic() {
        openFromYou("Friends")
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Emma"))
        text("Emma").performClick()
        text("Emma keeps their music private.").assertIsDisplayed()
        text("Listen along").assertDoesNotExist()
    }

    @Test
    fun tappingOrDraggingTheLoudnessGraphJumpsWithinTheSong() {
        logIn()
        tab("Listening").performClick()
        // "Marea bassa" lasts 3:46, so its middle is 1:53.
        described("Song position").performTouchInput { click(center) }
        text("1:53").assertIsDisplayed()

        described("Song position").performTouchInput { swipe(center, centerRight + Offset(300f, 0f)) }
        compose.onAllNodesWithText("3:46").assertCountEquals(2)

        described("Song position").performSemanticsAction(SemanticsActions.SetProgress) { it(60f) }
        text("1:00").assertIsDisplayed()
    }

    @Test
    fun profileSettingsChangeTheDefaultPrivacy() {
        openFromYou("Settings")
        text("Default privacy").assertIsDisplayed()
        text("Everyone nearby").assertIsSelected()
        text("Friends only").performClick()
        text("Friends only").assertIsSelected()

        described("Back").performClick()
        text("Only friends can see it").assertExists()
    }
}

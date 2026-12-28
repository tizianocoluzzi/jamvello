package com.jamvello.ui

import android.Manifest
import android.accessibilityservice.AccessibilityService
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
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

    private var container by mutableStateOf(AppContainer(hasDeveloperOptions = true))

    @Before
    fun openApp() {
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
        waitFor("Ada Conti")
        described("Search songs, artists or places").performTextInput("xyz")
        waitFor("Nothing found")
    }

    /** The search waits for a pause in typing. */
    private fun waitFor(text: String) = compose.waitUntil(5_000) {
        compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    }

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
        text("Default privacy").performScrollTo().assertIsDisplayed()
        text("Everyone nearby").assertIsSelected()
        text("Friends only").performScrollTo().performClick()
        text("Friends only").assertIsSelected()

        described("Back").performClick()
        text("Only friends can see it").assertExists()
    }

    @Test
    fun playlistsCanBeCreatedFilledAndDeleted() {
        openFromYou("Playlists")
        text("New playlist").performClick()
        described("Playlist name").performTextInput("Exam week")
        text("Create").performClick()
        text("Exam week").performClick()
        text("This playlist has no songs yet.").assertIsDisplayed()

        text("Add a song").performClick()
        text("Slow tram").performClick()
        text("1 song").assertIsDisplayed()
        described("Remove Slow tram").performClick()
        text("0 songs").assertIsDisplayed()

        text("Delete playlist").performClick()
        text("Delete").performClick()
        text("8 saved, 2 shared with friends").assertIsDisplayed()
        text("Exam week").assertDoesNotExist()
    }

    @Test
    fun friendRequestsCanBeAccepted() {
        openFromYou("Friends")
        text("@leo wants to be your friend").assertIsDisplayed()
        text("Accept").performClick()
        text("15 friends, 3 in earshot now").assertIsDisplayed()
        text("@leo wants to be your friend").assertDoesNotExist()
    }

    @Test
    fun theServerPageOpensFromLoginAndChecksTheAddress() {
        text("Server: Sample data").performScrollTo().performClick()
        text("Using sample data").assertIsDisplayed()
        described("Address").performTextInput("not an address")
        text("Connect").performClick()
        text("Enter an address such as 192.168.1.20:8000").assertIsDisplayed()
        described("Back").performClick()
        text("Log in").assertExists()
    }

    @Test
    fun theServerPageOpensFromSettingsAndLoggingOutReturnsToLogin() {
        openFromYou("Settings")
        text("Server").performScrollTo().performClick()
        described("Address").assertIsDisplayed()
        described("Back").performClick()
        text("Log out").performScrollTo().performClick()
        waitFor("Hear the music around you")
    }

    @Test
    fun theChosenThemeIsKept() {
        openFromYou("Settings")
        text("Appearance").performScrollTo().assertIsDisplayed()
        text("System").performScrollTo().assertIsSelected()
        text("Dark").performScrollTo().performClick()
        text("Dark").assertIsSelected()
        text("Light").assertIsNotSelected()

        described("Back").performClick()
        text("Settings").performScrollTo().performClick()
        text("Dark").performScrollTo().assertIsSelected()
    }

    @Test
    fun withoutDeveloperOptionsTheirControlsDoNotExist() {
        // A new container has a new session, so the app starts again from the login page.
        compose.runOnIdle { container = AppContainer() }
        text("Log in").assertExists()
        compose.onAllNodesWithText("Server", substring = true).assertCountEquals(0)

        openFromYou("Settings")
        text("Log out").performScrollTo().assertIsDisplayed()
        for (label in listOf("Developer options", "Test sounds", "Server")) text(label).assertDoesNotExist()
    }
}

package com.example.coders

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.coders.ui.screens.MultiOwnerLotteryScreen
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * Tests the main functionality of the multi-owner
 * lottery creation screen.
 */
@RunWith(AndroidJUnit4::class)
class MultiOwnerLotteryScreenTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val ownerId = "owner1"

    private val campsites = listOf(
        Campsite(
            id = "camp1",
            name = "Pine Lake",
            location = "Edmonton",
            campOwnerId = ownerId
        ),
        Campsite(
            id = "camp2",
            name = "Mountain View",
            location = "Jasper",
            campOwnerId = ownerId
        )
    )

    /**
     * Opens the lottery creation screen.
     */
    private fun openScreen(
        campsiteList: List<Campsite> = campsites
    ) {
        composeTestRule.setContent {
            val navController = rememberNavController()

            MaterialTheme {
                NavHost(
                    navController = navController,
                    startDestination = "home"
                ) {
                    composable("home") {
                        Button(onClick = {
                            navController.navigate("create")
                        }) {
                            Text("Open Lottery Screen")
                        }
                    }

                    composable("create") {
                        MultiOwnerLotteryScreen(
                            navController = navController,
                            campsites = campsiteList,
                            currentOwnerId = ownerId,
                            onCreateLottery = {
                                    _, _, _, _, _, _, _, _,
                                    _, _, _, _, _, _, _, _ ->
                            }
                        )
                    }
                }
            }
        }

        composeTestRule
            .onNodeWithText("Open Lottery Screen")
            .performClick()

        composeTestRule.waitForIdle()
    }

    /**
     * Checks that the given text is displayed.
     */
    private fun checkText(text: String) {
        composeTestRule.onNodeWithText(text)
            .performScrollTo()
            .assertIsDisplayed()
    }

    /**
     * Finds the Create Lottery button.
     */
    private fun createButton(): SemanticsNodeInteraction {
        return composeTestRule.onNode(
            hasText("Create Lottery") and hasClickAction()
        )
    }

    /**
     * Finds the checkbox beside a campsite.
     */
    private fun campsiteCheckbox(
        name: String
    ): SemanticsNodeInteraction {

        val campsite = composeTestRule.onNodeWithText(
            name,
            useUnmergedTree = true
        )

        campsite.performScrollTo()
        composeTestRule.waitForIdle()

        val position = campsite.fetchSemanticsNode()
            .boundsInRoot.center.y

        val checkboxes = composeTestRule.onAllNodes(
            isToggleable(),
            useUnmergedTree = true
        )

        val nodes = checkboxes.fetchSemanticsNodes()

        val index = nodes.indices
            .filter { checkboxes[it].isDisplayed() }
            .minByOrNull {
                abs(nodes[it].boundsInRoot.center.y - position)
            } ?: error("Checkbox not found")

        return checkboxes[index]
    }

    /**
     * Enters text into a form field.
     */
    private fun enterText(label: String, value: String) {
        composeTestRule.onNode(
            hasText(label) and hasSetTextAction()
        )
            .performScrollTo()
            .performTextReplacement(value)

        composeTestRule.waitForIdle()
    }

    /**
     * Tests that the main lottery sections are displayed.
     */
    @Test
    fun testScreenDisplayed() {
        openScreen()

        checkText("Select Your Campsites")
        checkText("Set Campsite Availability Period")
        checkText("Set Registration Period")
        checkText("Set Booking Period")
        checkText("Set Number of Winners")
        checkText("Choose Campsite Owners")
    }

    /**
     * Tests that available campsite information is displayed.
     */
    @Test
    fun testCampsitesDisplayed() {
        openScreen()

        checkText("Pine Lake")
        checkText("Edmonton")
        checkText("Mountain View")
        checkText("Jasper")
    }

    /**
     * Tests the message when no campsites are available.
     */
    @Test
    fun testNoCampsites() {
        openScreen(emptyList())

        checkText("You have no campsites available.")

        createButton().assertIsNotEnabled()
    }

    /**
     * Tests selecting a campsite.
     */
    @Test
    fun testSelectCampsite() {
        openScreen()

        campsiteCheckbox("Pine Lake").assertIsOff()

        campsiteCheckbox("Pine Lake").performClick()

        campsiteCheckbox("Pine Lake").assertIsOn()
    }

    /**
     * Tests deselecting a campsite.
     */
    @Test
    fun testDeselectCampsite() {
        openScreen()

        campsiteCheckbox("Pine Lake").performClick()
        campsiteCheckbox("Pine Lake").assertIsOn()

        campsiteCheckbox("Pine Lake").performClick()
        campsiteCheckbox("Pine Lake").assertIsOff()
    }

    /**
     * Tests selecting multiple campsites.
     */
    @Test
    fun testMultipleCampsites() {
        openScreen()

        campsiteCheckbox("Pine Lake").performClick()
        campsiteCheckbox("Mountain View").performClick()

        campsiteCheckbox("Pine Lake").assertIsOn()
        campsiteCheckbox("Mountain View").assertIsOn()
    }

    /**
     * Tests invalid and valid winner counts.
     */
    @Test
    fun testWinnerValidation() {
        openScreen()

        enterText("Number of Winners", "0")

        checkText("Enter a positive whole number.")

        enterText("Number of Winners", "-5")

        checkText("Enter a positive whole number.")

        enterText("Number of Winners", "5")

        composeTestRule
            .onNodeWithText("Enter a positive whole number.")
            .assertDoesNotExist()
    }

    /**
     * Tests invalid, valid and unlimited capacity.
     */
    @Test
    fun testCapacityValidation() {
        openScreen()

        enterText("Set Maximum Capacity", "0")

        checkText("Enter a positive whole number.")

        enterText("Set Maximum Capacity", "-10")

        checkText("Enter a positive whole number.")

        enterText("Set Maximum Capacity", "20")

        composeTestRule
            .onNodeWithText("Enter a positive whole number.")
            .assertDoesNotExist()

        enterText("Set Maximum Capacity", "")

        composeTestRule
            .onNodeWithText("Enter a positive whole number.")
            .assertDoesNotExist()
    }

    /**
     * Tests that incomplete lottery information
     * prevents lottery creation.
     */
    @Test
    fun testIncompleteLottery() {
        openScreen()

        createButton().assertIsNotEnabled()

        campsiteCheckbox("Pine Lake").performClick()

        enterText("Number of Winners", "5")
        enterText("Set Maximum Capacity", "20")

        createButton().assertIsNotEnabled()
    }

    /**
     * Tests returning to the previous screen.
     */
    @Test
    fun testBackNavigation() {
        openScreen()

        composeTestRule.onNodeWithText("Back")
            .performScrollTo()
            .performClick()

        composeTestRule
            .onNodeWithText("Open Lottery Screen")
            .assertIsDisplayed()
    }
}

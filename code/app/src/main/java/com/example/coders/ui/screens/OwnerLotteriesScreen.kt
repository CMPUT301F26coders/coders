/**
 * Hub for a campsite owner's lotteries: view, create, open, and join lotteries.
 *
 * Outstanding issues: None known.
 */

package com.example.coders.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.example.coders.AuthManager
import com.example.coders.Campsite
import com.example.coders.CampsiteRepo
import com.example.coders.Lottery
import com.example.coders.LotteryRepo
import com.example.coders.ProfileRepo

/**
 * Displays the lotteries created by the currently signed-in campsite owner.
 *
 * Retrieves the owner's profile, lotteries, campsite information, and lottery
 * invitations from Firebase. The screen uses real-time listeners to keep the
 * displayed information updated when changes occur in the database.
 *
 * Each lottery is displayed as a clickable card containing the lottery title
 * and the names of its associated campsites. Selecting a card navigates to
 * the corresponding lottery details screen.
 *
 * The screen allows campsite owners to:
 * - View their created lotteries.
 * - View the campsites associated with each lottery.
 * - Open the details of an existing lottery.
 * - Create a new lottery.
 * - Join another owner's lottery when a valid invitation exists.
 * - Return to the previous screen.
 *
 * The Add Lottery button is enabled when a valid owner profile is loaded.
 * The Join Lottery button is enabled when the owner has at least one
 * eligible lottery invitation.
 *
 * Firebase listeners are removed when their corresponding effects are
 * disposed to prevent unnecessary background updates.
 *
 * @param navController The navigation controller used to navigate between
 * the lottery creation, lottery details, lottery joining, and previous screens.
 */
@Composable
fun OwnerLotteriesScreen(navController: NavController) {

    // Repositories responsible for retrieving authentication,
    // profile, lottery, and campsite information from Firebase.
    val context = LocalContext.current
    val authManager = remember { AuthManager(context.applicationContext) }
    val profileRepo = remember { ProfileRepo() }
    val lotteryRepo = remember { LotteryRepo() }
    val campsiteRepo = remember { CampsiteRepo() }

    // Stores the unique profile ID of the currently signed-in owner.
    var ownerId by remember { mutableStateOf("") }

    // Stores the lotteries created by the current owner.
    var lotteries by remember { mutableStateOf<List<Lottery>>(emptyList()) }

    // Stores campsite information used to display campsite names
    // associated with each lottery.
    var campsites by remember { mutableStateOf<List<Campsite>>(emptyList()) }

    // Controls whether the loading indicator is displayed.
    var isLoading by remember { mutableStateOf(true) }

    // Stores all lotteries so invitations and lotteries this owner joined
    // can both be shown on this screen.
    var sharedLotteries by remember {
        mutableStateOf<List<Lottery>>(emptyList())
    }

    /**
     * Retrieves the currently signed-in user's profile from Firebase.
     *
     * Uses AuthManager to retrieve the locally stored user ID and
     * ProfileRepo to retrieve the corresponding profile.
     *
     * If a profile is successfully retrieved, its unique ID is stored
     * in ownerId. This ID is then used to retrieve the owner's lotteries
     * and determine which lottery invitations belong to the owner.
     *
     * If no user is signed in or no profile is returned, the owner ID
     * remains empty and the loading state is cleared.
     *
     * This effect runs when the screen first enters composition.
     */
    LaunchedEffect(Unit) {
        val id = authManager.getCurrentUserId()

        if (id != null) {
            profileRepo.getProfileById(id) { profile, error ->
                if (profile != null) {
                    ownerId = profile.id
                }
                isLoading = false
            }
        } else {
            isLoading = false
        }
    }

    /**
     * Retrieves lotteries created by the currently signed-in owner.
     *
     * Registers a real-time Firebase listener using the owner's unique ID.
     * Whenever the owner's lottery information changes, the local lottery
     * list is updated and the screen recomposes to display the latest data.
     *
     * The loading state is cleared when lottery information is received
     * or when the listener reports an error.
     *
     * No listener is created when the owner ID is empty.
     *
     * The listener is removed when the owner ID changes or when the
     * screen leaves composition.
     */
    DisposableEffect(ownerId) {

        val listener = if (ownerId.isNotEmpty()) {
            lotteryRepo.listenForOwnerLotteries(
                ownerId = ownerId,
                onUpdate = {
                    lotteries = it
                    isLoading = false
                },
                onError = {
                    isLoading = false
                }
            )
        } else {
            null
        }

        onDispose {
            listener?.remove()
        }
    }

    /**
     * Retrieves campsite information from Firebase.
     *
     * Registers a real-time listener that updates the local campsite list
     * whenever campsite information changes in the database.
     *
     * The campsite list is used to match the campsite IDs stored in each
     * lottery with their corresponding campsite names. This allows lottery
     * cards to display readable campsite names instead of unique IDs.
     *
     * The listener is only registered when a valid owner ID is available.
     *
     * The listener is removed when the owner ID changes or when the
     * screen leaves composition.
     */
    DisposableEffect(ownerId) {

        val listener = if (ownerId.isNotEmpty()) {
            campsiteRepo.listenForCampsites(
                onUpdate = {
                    campsites = it
                }
            )
        } else {
            null
        }

        onDispose {
            listener?.remove()
        }
    }

    /**
     * Retrieves and filters lottery invitations for the current owner.
     *
     * Registers a real-time listener for all lotteries stored in Firebase.
     * The retrieved lotteries are filtered to include only invitations
     * that satisfy the following conditions:
     *
     * - The lottery allows other campsite owners to participate.
     * - The current owner is included in the invited owner IDs.
     * - The current owner is not the creator of the lottery.
     * - The current owner has not already joined the lottery.
     * - The lottery draw has not been completed.
     *
     * Eligible lotteries are stored in invitedLotteries, which determines
     * whether the Join Lottery button is enabled.
     *
     * The invitation list is cleared when the owner ID changes or when
     * Firebase reports an error.
     *
     * The listener is removed when the owner ID changes or when the
     * screen leaves composition.
     */
    DisposableEffect(ownerId) {

        sharedLotteries = emptyList()

        val listener = if (ownerId.isNotEmpty()) {

            lotteryRepo.listenForAllLotteries(
                onUpdate = { allLotteries ->

                    sharedLotteries = allLotteries
                },
                onError = {
                    sharedLotteries = emptyList()
                }
            )

        } else {
            null
        }

        onDispose {
            listener?.remove()
        }
    }

    val invitedLotteries = sharedLotteries.filter {
        it.allowOtherOwners &&
                ownerId in it.invitedOwnerIds &&
                it.campOwnerId != ownerId &&
                ownerId !in it.participatingOwnerIds &&
                !it.drawCompleted
    }
    val joinedLotteries = sharedLotteries.filter {
        it.campOwnerId != ownerId && ownerId in it.participatingOwnerIds
    }

    /**
     * Displays the main layout of the owner's lottery management screen.
     *
     * The layout contains a back button, screen title, lottery list,
     * Add Lottery button, and Join Lottery button.
     *
     * Safe drawing padding prevents screen content from overlapping
     * system interface elements, while additional padding provides
     * consistent spacing around the screen.
     *
     * The lottery display area uses the remaining available vertical
     * space so that the action buttons remain below the lottery list.
     */
    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(20.dp)
    ) {

        // Returns the owner to the previous screen by removing
        // the current screen from the navigation back stack.
        TextButton(
            onClick = { navController.popBackStack() }
        ) {
            Text("Back")
        }

        Spacer(modifier = Modifier.height(20.dp))

        // Displays the centered title of the lottery management screen.
        Text(
            text = "Lotteries",
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )

        Spacer(modifier = Modifier.height(30.dp))

        /**
         * Displays the current state of the owner's lottery list.
         *
         * The content depends on the information retrieved from Firebase:
         *
         * - Loading: displays a centered progress indicator.
         * - Empty: displays a message indicating that no lotteries exist.
         * - Available: displays the owner's lotteries in a scrollable list.
         *
         * The weighted layout allows this section to occupy the remaining
         * available space between the title and the action buttons.
         */
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {

            when {

                // Displays a loading indicator while lottery
                // information is being retrieved.
                isLoading -> {
                    CircularProgressIndicator(
                        modifier = Modifier.align(Alignment.Center)
                    )
                }

                // Displays an informational message when the
                // current lottery list contains no lotteries.
                lotteries.isEmpty() && invitedLotteries.isEmpty() && joinedLotteries.isEmpty() -> {
                    Text(
                        text = "You have no lotteries yet.",
                        fontSize = 18.sp,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }

                // Displays the available lotteries in a vertically
                // scrollable list with spacing between each card.
                else -> {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(15.dp)
                    ) {

                        items(lotteries) { lottery ->

                            // Finds the campsites associated with the
                            // current lottery by matching campsite IDs.
                            val names = campsites.filter {
                                it.id in lottery.campsiteIds
                            }

                            // Converts the matching campsite names into
                            // a single comma-separated string for display.
                            val campsiteNames = names.joinToString(", ") {
                                it.name
                            }

                            /**
                             * Displays an individual lottery card.
                             *
                             * Each card contains the lottery title, the
                             * names of its associated campsites, and a
                             * navigation arrow.
                             *
                             * Selecting the card navigates to the lottery
                             * details screen using the lottery's unique ID.
                             * This ensures that the selected lottery's
                             * information is displayed on the next screen.
                             */
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        navController.navigate("ownerLotteryDetails/${lottery.id}")
                                    },
                                shape = RoundedCornerShape(15.dp)
                            ) {

                                // Arranges the lottery information and
                                // navigation arrow horizontally.
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(20.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {

                                    // Displays the lottery title and
                                    // associated campsite names vertically.
                                    Column(
                                        modifier = Modifier.weight(1f)
                                    ) {

                                        // Displays the title of the lottery card.
                                        Text(
                                            text = "Booking Lottery",
                                            fontSize = 18.sp,
                                            fontWeight = FontWeight.Bold
                                        )

                                        Spacer(modifier = Modifier.height(8.dp))

                                        // Displays the names of all matching
                                        // campsites associated with the lottery.
                                        Text(
                                            text = campsiteNames
                                        )

                                    }

                                    // Indicates that the lottery card can
                                    // be selected to view additional details.
                                    Text(
                                        text = "→",
                                        fontSize = 24.sp
                                    )
                                }
                            }
                        }

                        /**
                         * Displays lotteries that the current owner
                         * has been invited to by another campsite owner.
                         */
                        items(invitedLotteries) { lottery ->

                            // Gets the campsite names for the invited lottery.
                            val campsiteNames = campsites.filter {
                                it.id in lottery.campsiteIds
                            }.joinToString(", ") {
                                it.name
                            }

                            // Stores the name of the owner who created the lottery.
                            var creatorName by remember(lottery.campOwnerId) {
                                mutableStateOf("Unknown Owner")
                            }

                            // Retrieves the creator's name from Firebase.
                            LaunchedEffect(lottery.campOwnerId) {
                                profileRepo.getProfileById(
                                    lottery.campOwnerId
                                ) { profile, _ ->
                                    creatorName = profile?.name ?: "Unknown Owner"
                                }
                            }

                            // Displays the invitation card.
                            InvitedLotteryCard(
                                ownerName = creatorName,
                                campsiteNames = campsiteNames,
                                joined = false,
                                onClick = {
                                    navController.navigate(
                                        "ownerInvitedLottery/${lottery.id}"
                                    )
                                }
                            )
                        }

                        items(joinedLotteries) { lottery ->
                            val campsiteNames = campsites.filter {
                                it.id in lottery.campsiteIds
                            }.joinToString(", ") { it.name }

                            var creatorName by remember(lottery.campOwnerId) {
                                mutableStateOf("Unknown Owner")
                            }

                            LaunchedEffect(lottery.campOwnerId) {
                                profileRepo.getProfileById(lottery.campOwnerId) { profile, _ ->
                                    creatorName = profile?.name ?: "Unknown Owner"
                                }
                            }

                            InvitedLotteryCard(
                                ownerName = creatorName,
                                campsiteNames = campsiteNames,
                                joined = true,
                                onClick = {
                                    navController.navigate("ownerInvitedLottery/${lottery.id}")
                                }
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        /**
         * Provides access to the lottery creation screen.
         *
         * Navigates to the multiOwnerLottery route, where the campsite
         * owner can configure and create a new lottery.
         *
         * The button is only enabled when the owner ID is not empty,
         * preventing users without a loaded profile from accessing
         * lottery creation through this button.
         */
        Button(
            onClick = {
                navController.navigate("multiOwnerLottery")
            },
            enabled = ownerId.isNotEmpty(),
            modifier = Modifier.align(Alignment.CenterHorizontally)
        ) {
            Text("+ Add Lottery")
        }

        Spacer(modifier = Modifier.height(10.dp))

        /**
         * Provides access to the lottery joining screen.
         *
         * Navigates to the joinMultiOwnerLottery route, where the current
         * owner can view eligible lottery invitations and select campsites
         * to contribute to another owner's lottery.
         *
         * The button is enabled only when:
         * - The current owner has a non-empty profile ID.
         * - At least one eligible lottery invitation is available.
         *
         * The invitation list is updated by the Firebase lottery listener,
         * allowing the button's enabled state to respond to changes in
         * lottery invitations.
         */
        Button(
            onClick = {
                navController.navigate("joinMultiOwnerLottery")
            },
            enabled = ownerId.isNotEmpty() &&
                    invitedLotteries.isNotEmpty(),
            modifier = Modifier.align(Alignment.CenterHorizontally)
        ) {
            Text("Join Lottery")
        }

        Spacer(modifier = Modifier.height(20.dp))
    }

}

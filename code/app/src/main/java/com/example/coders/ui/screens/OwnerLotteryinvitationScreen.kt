/**
 * Shows a lottery invitation from another campsite owner and lets the invited owner leave it.
 *
 * Outstanding issues: OwnerInvitedLotteryScreen is not wired into navigation.
 */

package com.example.coders.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import com.example.coders.LOTTERY_TIME_ZONE_LABEL
import com.example.coders.CampOwnerLotteryStatus

/**
 * Displays a lottery invitation received from another campsite owner.
 *
 * @param ownerName Name of the owner who created the lottery.
 * @param campsiteNames Names of the campsites in the lottery.
 * @param onClick Opens the lottery information screen.
 */
@Composable
fun InvitedLotteryCard(
    ownerName: String,
    campsiteNames: String,
    joined: Boolean = false,
    onClick: () -> Unit
) {

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                onClick()
            },
        shape = RoundedCornerShape(15.dp)
    ) {

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {

            Column(
                modifier = Modifier.weight(1f)
            ) {

                Text(
                    text = if (joined) "Joined Lottery from $ownerName" else "Lottery Invite from $ownerName",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(text = campsiteNames)
            }

            Text(
                text = "→",
                fontSize = 24.sp
            )
        }
    }
}

/**
 * Displays information about a lottery received from another owner.
 *
 * Loads lottery information, campsite information and the creator's
 * name from Firebase.
 *
 * Allows the invited owner to leave the lottery without deleting it.
 *
 * @param navController Controls navigation between screens.
 * @param lotteryId ID of the selected lottery.
 */
@Composable
fun OwnerInvitedLotteryScreen(
    navController: NavController,
    lotteryId: String
) {

    val context = LocalContext.current

    val authManager = remember {
        AuthManager(context.applicationContext)
    }

    val profileRepo = remember { ProfileRepo() }
    val lotteryRepo = remember { LotteryRepo() }
    val campsiteRepo = remember { CampsiteRepo() }

    var ownerId by remember { mutableStateOf("") }

    var creatorName by remember {
        mutableStateOf("")
    }

    var lottery by remember {
        mutableStateOf<Lottery?>(null)
    }

    var campsites by remember {
        mutableStateOf<List<Campsite>>(emptyList())
    }

    var loading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf("") }

    var showLeaveConfirmation by remember {
        mutableStateOf(false)
    }

    var isLeaving by remember { mutableStateOf(false) }
    var leaveError by remember { mutableStateOf("") }

    // Get the currently signed-in owner's ID.
    LaunchedEffect(Unit) {

        val id = authManager.getCurrentUserId()

        if (id != null) {

            profileRepo.getProfileById(id) { profile, _ ->

                if (profile != null) {
                    ownerId = profile.id
                } else {
                    errorMessage = "Please sign in."
                    loading = false
                }
            }

        } else {
            errorMessage = "Please sign in."
            loading = false
        }
    }

    // Load the selected lottery from Firebase.
    LaunchedEffect(ownerId, lotteryId) {

        if (ownerId.isNotEmpty()) {

            lotteryRepo.getLotteryById(lotteryId) { result, error ->

                if (error != null || result == null) {

                    errorMessage = "Unable to load lottery."
                    loading = false

                } else if (
                    result.campOwnerId == ownerId ||
                    (ownerId !in result.invitedOwnerIds &&
                            ownerId !in result.participatingOwnerIds)
                ) {

                    errorMessage = "You are not invited to this lottery."
                    loading = false

                } else {

                    lottery = result

                    // Get the name of the owner who created the lottery.
                    profileRepo.getProfileById(
                        result.campOwnerId
                    ) { profile, _ ->

                        creatorName = profile?.name ?: "Unknown Owner"
                        loading = false
                    }
                }
            }
        }
    }

    // Load campsite information from Firebase.
    DisposableEffect(ownerId) {

        val listener = if (ownerId.isNotEmpty()) {

            campsiteRepo.listenForCampsites(
                onUpdate = {
                    campsites = it
                },
                onError = {
                    errorMessage = "Unable to load campsites."
                }
            )

        } else {
            null
        }

        onDispose {
            listener?.remove()
        }
    }

    // Close repository listeners when leaving the screen.
    DisposableEffect(Unit) {
        onDispose {
            profileRepo.close()
            campsiteRepo.close()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp)
    ) {

        TextButton(
            onClick = {
                navController.popBackStack()
            },
            enabled = !isLeaving
        ) {
            Text("Back")
        }

        Spacer(modifier = Modifier.height(15.dp))

        Text(
            text = "Lottery Info",
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold
        )

        Spacer(modifier = Modifier.height(25.dp))

        if (loading) {

            CircularProgressIndicator()

        } else if (errorMessage.isNotEmpty()) {

            Text(errorMessage)

        } else {

            val currentLottery = lottery

            if (currentLottery != null) {

                val selectedCampsites = campsites.filter {
                    it.id in currentLottery.campsiteIds
                }

                val campsiteNames = selectedCampsites.joinToString(", ") {
                    it.name
                }

                val campsiteLocations = selectedCampsites.joinToString(", ") {
                    it.location
                }

                Card(
                    modifier = Modifier.fillMaxWidth()
                ) {

                    Column(
                        modifier = Modifier.padding(20.dp)
                    ) {

                        Text(
                            text = if (campsiteNames.isEmpty()) {
                                "Lottery Details"
                            } else {
                                "$campsiteNames Lottery"
                            },
                            fontSize = 23.sp,
                            fontWeight = FontWeight.Bold
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        Text("Invited by $creatorName")

                        Spacer(modifier = Modifier.height(8.dp))

                        Text(campsiteLocations)

                        Text(
                            text = "Times shown in $LOTTERY_TIME_ZONE_LABEL",
                            style = MaterialTheme.typography.bodySmall
                        )

                        Spacer(modifier = Modifier.height(25.dp))

                        // Campsite period.
                        LotteryPeriod(
                            title = "Campsite Period",
                            startDate = currentLottery.availabilityStartDate,
                            startTime = currentLottery.availabilityStartTime,
                            endDate = currentLottery.availabilityEndDate,
                            endTime = currentLottery.availabilityEndTime
                        )

                        Spacer(modifier = Modifier.height(25.dp))

                        // Registration period.
                        LotteryPeriod(
                            title = "Registration Period",
                            startDate = currentLottery.registrationStartDate,
                            startTime = currentLottery.registrationStartTime,
                            endDate = currentLottery.registrationEndDate,
                            endTime = currentLottery.registrationEndTime
                        )

                        Spacer(modifier = Modifier.height(25.dp))

                        // Booking period.
                        LotteryPeriod(
                            title = "Booking Period",
                            startDate = currentLottery.bookingStartDate,
                            startTime = currentLottery.bookingStartTime,
                            endDate = currentLottery.bookingEndDate,
                            endTime = currentLottery.bookingEndTime
                        )

                        Spacer(modifier = Modifier.height(25.dp))

                        Text(
                            text = "Number of Winners",
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold
                        )

                        Text(
                            text = currentLottery.winnerCount.toString(),
                            fontSize = 25.sp
                        )

                        Spacer(modifier = Modifier.height(25.dp))

                        Text(
                            text = "Status",
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold
                        )

                        if (ownerId in currentLottery.participatingOwnerIds) {
                            Text("Joined")
                        } else {
                            Text("Invited")
                        }

                        Spacer(modifier = Modifier.height(30.dp))

                        // Leave lottery button.
                        Button(
                            onClick = {
                                showLeaveConfirmation = true
                            },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !isLeaving &&
                                    !currentLottery.drawCompleted &&
                                    currentLottery.status == CampOwnerLotteryStatus.Active,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError
                            )
                        ) {
                            Text("Leave Lottery")
                        }

                        if (leaveError.isNotEmpty()) {

                            Text(
                                text = leaveError,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }

                // Confirm before leaving the lottery.
                if (showLeaveConfirmation) {

                    AlertDialog(
                        onDismissRequest = {
                            if (!isLeaving) {
                                showLeaveConfirmation = false
                            }
                        },

                        title = {
                            Text("Leave Lottery?")
                        },

                        text = {
                            Text("Are you sure you want to leave this lottery?")
                        },

                        confirmButton = {

                            TextButton(
                                enabled = !isLeaving,
                                onClick = {

                                    isLeaving = true
                                    leaveError = ""

                                    lotteryRepo.leaveOwnerLottery(
                                        lotteryId = lotteryId,
                                        ownerId = ownerId
                                    ) { error ->

                                        isLeaving = false
                                        showLeaveConfirmation = false

                                        if (error == null) {

                                            navController.popBackStack()

                                        } else {

                                            leaveError = error.message
                                                ?: "Unable to leave lottery."
                                        }
                                    }
                                }
                            ) {
                                Text("Leave")
                            }
                        },

                        dismissButton = {

                            TextButton(
                                enabled = !isLeaving,
                                onClick = {
                                    showLeaveConfirmation = false
                                }
                            ) {
                                Text("Cancel")
                            }
                        }
                    )
                }
            }
        }
    }
}

/**
 * Displays the start and end dates and times of a lottery period.
 *
 * @param title Name of the lottery period.
 * @param startDate Starting date.
 * @param startTime Starting time.
 * @param endDate Ending date.
 * @param endTime Ending time.
 */
@Composable
private fun LotteryPeriod(
    title: String,
    startDate: String,
    startTime: String,
    endDate: String,
    endTime: String
) {

    Text(
        text = title,
        fontSize = 19.sp,
        fontWeight = FontWeight.Bold
    )

    Spacer(modifier = Modifier.height(8.dp))

    Text("From: $startDate $startTime")

    Text("To: $endDate $endTime")
}

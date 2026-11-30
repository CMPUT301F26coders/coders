/**
 * Lists the signed-in user's conversations and opens them in the chat screen.
 *
 * Outstanding issues: None known.
 */

package com.example.coders.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.example.coders.R
import com.example.coders.SignedInProfile
import com.example.coders.Conversation
import android.util.Log
import androidx.compose.runtime.*
import com.example.coders.ConversationRepo
import com.example.coders.CampsiteRepo
import com.example.coders.ProfileRepo
import com.example.coders.MessageSummary
import com.example.coders.MessageBox
import com.example.coders.ReservationRepo
import com.example.coders.ReservationStatus
import com.example.coders.ViewMode
import com.example.coders.UserSession


/**
 * Displays the messages screen. Allows users to navigate to the chat screen.
 *
 * @param navController The navigation controller.
 * @return The messages screen.
 */

@Composable
fun MessagesScreen(navController: NavController) {

    val profile by SignedInProfile().rememberSignedInProfile()
    val conversationRepo = remember { ConversationRepo() }
    val profileRepo = remember { ProfileRepo() }
    val campsiteRepo = remember { CampsiteRepo() }
    val reservationRepo = remember { ReservationRepo() }

    var conversations by remember(profile?.id) {
        mutableStateOf<List<Conversation>>(emptyList())
    }

    var isLoading by remember(profile?.id) {
        mutableStateOf(true)
    }

    var loadError by remember(profile?.id) {
        mutableStateOf<String?>(null)
    }




    DisposableEffect(profileRepo, campsiteRepo) {
        onDispose {
            profileRepo.close()
            campsiteRepo.close()
        }
    }
    // Create missing conversations for active and past reservations
    DisposableEffect(profile?.id, UserSession.viewMode, reservationRepo, conversationRepo) {
        val userId = profile?.id

        val listener = if (!userId.isNullOrBlank()) {
            when (UserSession.viewMode) {
                ViewMode.ENTRANT -> {
                    reservationRepo.listenForEntrantReservations(
                        entrantId = userId,
                        onUpdate = { reservations ->
                            reservations.filter {
                                it.status == ReservationStatus.Active ||
                                        it.status == ReservationStatus.Past
                            }.forEach { reservation ->
                                conversationRepo.createConversationsForReservation(
                                    reservation
                                )
                            }
                        },
                        onError = { error ->
                            Log.e("MessagesScreen", "Failed to load reservations", error)
                        }
                    )
                }

                ViewMode.CAMP_OWNER -> {
                    reservationRepo.listenForOwnerReservations(
                        campOwnerId = userId,
                        onUpdate = { reservations ->
                            reservations.filter {
                                it.status == ReservationStatus.Active ||
                                        it.status == ReservationStatus.Past
                            }.forEach { reservation ->
                                conversationRepo.createConversationsForReservation(
                                    reservation
                                )
                            }
                        },
                        onError = { error ->
                            Log.e("MessagesScreen", "Failed to load reservations", error)
                        }
                    )
                }

                else -> null
            }
        } else {
            null
        }

        onDispose {
            listener?.remove()
        }
    }

    // Listen for conversations belonging to the signed-in user
    DisposableEffect(profile?.id, conversationRepo) {

        val userId = profile?.id

        val listener = if (!userId.isNullOrBlank()) {

            conversationRepo.listenForUserConversations(
                userId = userId,

                onUpdate = { updatedConversations ->
                    conversations = updatedConversations
                    isLoading = false
                    loadError = null
                },

                onError = { error ->
                    Log.e(
                        "MessagesScreen",
                        "Failed to load conversations",
                        error
                    )
                    loadError = "Failed to load conversations."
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

    // Convert Firestore conversations into display summaries
    var messageSummaries by remember(profile?.id) {
        mutableStateOf<List<MessageSummary>>(emptyList())
    }

    DisposableEffect(conversations, profile?.id, profileRepo, campsiteRepo) {

        var disposed = false
        val summaries = MutableList<MessageSummary?>(conversations.size) { null }
        if (conversations.isEmpty()) {
            messageSummaries = emptyList()
        }

        conversations.forEachIndexed { index, conversation ->

            val otherPersonId = when (profile?.id) {
                conversation.campOwnerId -> conversation.entrantId
                conversation.entrantId -> conversation.campOwnerId
                else -> return@forEachIndexed
            }

            //if (otherPersonId.isBlank() || conversation.campsiteId.isBlank()) {
            //    return@forEachIndexed
            //}

            profileRepo.getProfileById(otherPersonId) { otherPerson, _ ->

                if (!disposed) {
                    campsiteRepo.getCampsiteById(conversation.campsiteId) { campsite, _ ->

                        if (!disposed) {
                            val latestMessage = conversation.messages.lastOrNull()

                            summaries[index] = MessageSummary(
                                campsiteName = campsite?.name ?: "Unknown campsite",
                                otherPersonName = otherPerson?.name ?: "Unknown user",
                                latestMessage = latestMessage?.content ?: "No messages yet",
                                latestDate = latestMessage?.date ?: "",
                                conversationId = conversation.id
                            )

                            messageSummaries = summaries.filterNotNull()
                        }
                    }
                }
            }
        }

        onDispose {
            disposed = true
        }
    }

    Scaffold(
        bottomBar = {
            AppBottomBar(navController = navController)
        }
    ) { innerPadding ->

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {

            Text(
                text = "Messages",
                fontSize = 35.sp,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(25.dp))

            when {
                profile == null || isLoading -> {
                    CircularProgressIndicator()
                }

                loadError != null -> {
                    Text(
                        text = loadError.orEmpty(),
                        color = MaterialTheme.colorScheme.error
                    )
                }

                conversations.isEmpty() -> {
                    Text("No conversations yet.")
                }

                messageSummaries.isEmpty() -> {
                    CircularProgressIndicator()
                }
                else -> {
                    messageSummaries.forEach { summary ->

                        MessageBox(
                            name = summary.campsiteName,
                            otherPerson = summary.otherPersonName,
                            message = summary.latestMessage,
                            date = summary.latestDate,
                            picture = R.drawable.ic_launcher_foreground,
                            conversationId = summary.conversationId,
                            navController = navController
                        )
                    }
                }
            }
        }
    }
}

/**
 * Lists the reviews written for a campsite and lets admins delete them with a reason.
 *
 * Outstanding issues: None known.
 */

package com.example.coders.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.example.coders.ReservationReview
import com.example.coders.ReservationReviewRepo
import com.example.coders.ProfileRepo
import com.example.coders.CampsiteRepo
import com.example.coders.UserRole
import com.example.coders.SignedInProfile

/**
 * Displays an individual campsite review.
 *
 * Shows the entrant's name and written review.
 *
 * @param review The reservation review to display.
 * @param name The name of the entrant who submitted the review.
 */
@Composable
fun ReviewRow(review: ReservationReview, name: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = name,
            fontWeight = FontWeight.Bold
        )

        Text(text = review.content)
    }
}

/**
 * Displays all reviews for a selected campsite.
 *
 * Retrieves the campsite name, reviews, and reviewer names from Firebase.
 * Displays loading, error, and empty states when necessary.
 * Allows administrators to delete reviews and record the deletion reason.
 *
 * @param navController Used to navigate back to the previous screen.
 * @param campsiteId The ID of the campsite whose reviews are displayed.
 */
@Composable
fun CampsiteReviewsScreen(
    navController: NavController,
    campsiteId: String
) {
    val profile by SignedInProfile().rememberSignedInProfile()

    var reviews by remember(campsiteId) {
        mutableStateOf<List<ReservationReview>?>(emptyList())
    }

    var reviewerNames by remember(campsiteId) {
        mutableStateOf<Map<String, String>>(emptyMap())
    }

    var campsiteName by remember(campsiteId) {
        mutableStateOf("")
    }

    val reviewRepo = remember { ReservationReviewRepo() }
    val profileRepo = remember { ProfileRepo() }
    val campsiteRepo = remember { CampsiteRepo() }
    val deletionRepo = remember { DeletionRepo() }

    var isLoadingReview by remember(campsiteId) {
        mutableStateOf(true)
    }

    var backClicked by remember {
        mutableStateOf(false)
    }

    var reviewError by remember(campsiteId) {
        mutableStateOf<Exception?>(null)
    }

    var reviewToDelete by remember(campsiteId) {
        mutableStateOf<ReservationReview?>(null)
    }

    DisposableEffect(profileRepo, campsiteRepo) {
        onDispose {
            profileRepo.close()
            campsiteRepo.close()
        }
    }

    LaunchedEffect(campsiteId) {
        campsiteRepo.getCampsiteById(campsiteId) { campsite, error ->
            if (campsite != null) {
                campsiteName = campsite.name
            }
        }

        reviewRepo.getReviewsByCampsite(campsiteId) { result, error ->
            reviews = result
            reviewError = error
            isLoadingReview = false

            result?.map { it.entrantId }?.distinct()?.forEach { entrantId ->
                profileRepo.getProfileById(entrantId) { profile, error ->
                    if (profile != null) {
                        reviewerNames = reviewerNames +
                                (entrantId to profile.name)
                    }
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        TextButton(
            onClick = {
                if (!backClicked) {
                    backClicked = true
                    if (!navController.popBackStack()) {
                        backClicked = false
                    }
                }
            },
            enabled = !backClicked
        ) {
            Text("Back")
        }

        Text(
            text = campsiteName,
            fontWeight = FontWeight.Bold,
            fontSize = 24.sp
        )

        when {
            isLoadingReview -> {
                CircularProgressIndicator()
            }

            reviewError != null -> {
                Text("Failed to load reviews")
            }

            reviews.isNullOrEmpty() -> {
                Text("No reviews yet")
            }

            else -> {
                LazyColumn {
                    items(
                        items = reviews.orEmpty(),
                        key = { it.reservationId }
                    ) { review ->

                        ReviewRow(
                            review = review,
                            name = reviewerNames[review.entrantId]
                                ?: "Unknown"
                        )

                        if (profile?.role == UserRole.ADMIN) {
                            DeleteButton(
                                onDelete = {
                                    reviewToDelete = review
                                }
                            )
                        }

                        HorizontalDivider()
                    }
                }
            }
        }

        reviewToDelete?.let { review ->
            DeleteConfirmationDialogAdmin(
                itemName = "this review",

                onConfirm = { reason ->
                    reviewToDelete = null

                    val currentProfile = profile
                    if (currentProfile?.role == UserRole.ADMIN) {
                        reviewRepo.deleteReview(review.reservationId) { error ->
                            if (error == null) {
                                reviews = reviews.orEmpty().filterNot {
                                    it.reservationId == review.reservationId
                                }
                                    val deletion = Deletion(
                                        deletedObjectId = review.reservationId,
                                        collectionName = "reservationReviews",
                                        reason = reason,
                                        objectDeletedBy = currentProfile.id,
                                        objectCreatedBy = review.entrantId
                                    )

                                    deletionRepo.addDeletion(deletion)

                            } else {
                                reviewError = error
                            }
                        }
                    }
                },

                onDismiss = {
                    reviewToDelete = null
                }
            )
        }
    }
}

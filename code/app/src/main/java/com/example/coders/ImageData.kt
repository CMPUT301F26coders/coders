/**
 * Defines the Image model and the repositories for campsite gallery, profile, and campsite
 * listing images stored in Firestore.
 *
 * Outstanding issues: None known.
 */

package com.example.coders

import androidx.compose.runtime.mutableStateListOf
import com.google.firebase.Firebase
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.firestore
import java.util.UUID

/**
 * Represents an image associated with a campsite.
 *
 * @property url The URL of the image.
 * @property description A description of the image.
 * @property id The unique identifier of the image.
 * @property campsiteId The ID of the campsite associated with the image.
 * @property uploaderId The ID of the profile that uploaded the image.
 */
data class Image(
    val url: String = "",
    val description: String = "",
    val id: String = UUID.randomUUID().toString(),
    val campsiteId: String = "",
    val uploaderId: String = ""
)

/**
 * Represents a repository of image.
 *
 * @property _images A list of image.
 * @property imageRef The reference to the image collection in the database.
 * @property db The database.
 */
class ImageRepo : AutoCloseable {
    private val db = Firebase.firestore
    private val imageRef = db.collection("images")

    private val _images = mutableStateListOf<Image>()

    /**
     * Adds a image to the repository.
     *
     * @param image The image record to save or add.
     * @param onComplete Called with `null` on success or the error on failure.
     */
    fun addImage(image: Image, onComplete: (Exception?) -> Unit = {}) {
        imageRef.document(image.id).set(image)
            .addOnSuccessListener { onComplete(null) }
            .addOnFailureListener { error -> onComplete(error) }
    }

    /**
     * Updates an image record by its stable ID.
     *
     * @param image The image record to update.
     * @param onComplete Called with `null` on success or the error on failure.
     */
    fun updateImage(image: Image, onComplete: (Exception?) -> Unit = {}) {
        imageRef.document(image.id).set(image)
            .addOnSuccessListener { onComplete(null) }
            .addOnFailureListener { error -> onComplete(error) }
    }

    /**
     * Deletes a image from the repository.
     *
     * @param image The image record to delete.
     * @param onComplete Called with `null` on success or the error on failure.
     */
    fun deleteImage(image: Image, onComplete: (Exception?) -> Unit = {}) {
        deleteImage(image.id, onComplete)
    }

    /**
     * Deletes an image by its document ID.
     *
     * @param id The stable document ID.
     * @param onComplete Called with `null` on success or the error on failure.
     */
    fun deleteImage(id: String, onComplete: (Exception?) -> Unit = {}) {
        imageRef.document(id).delete()
            .addOnSuccessListener { onComplete(null) }
            .addOnFailureListener { error -> onComplete(error) }
    }



    /**
     * Returns the images currently loaded by the compatibility listener.
     *
     * @return The images currently loaded by the repository.
     */
    fun getAllImages(): List<Image> = _images.toList()

    /**
     * Fetches one image by document ID.
     *
     * @param id The stable document ID.
     * @param onComplete Called with the result and no error, or `null` and the error.
     */
    fun getImageById(id: String, onComplete: (Image?, Exception?) -> Unit) {
        imageRef.document(id).get()
            .addOnSuccessListener { document -> onComplete(imageFromDocument(document), null) }
            .addOnFailureListener { error -> onComplete(null, error) }
    }

    /**
     * Loads images associated with a campsite once.
     *
     * @param campsiteId The campsite document ID.
     * @param onComplete Called with the result and no error, or `null` and the error.
     */
    fun getImagesForCampsite(
        campsiteId: String,
        onComplete: (List<Image>?, Exception?) -> Unit
    ) {
        imageRef.whereEqualTo("campsiteId", campsiteId).get()
            .addOnSuccessListener { snapshot ->
                onComplete(snapshot.documents.mapNotNull(::imageFromDocument), null)
            }
            .addOnFailureListener { error -> onComplete(null, error) }
    }

    /**
     * Observes all image records, for administrative browsing.
     *
     * @param onUpdate Called with the current data after it loads or changes.
     * @param onError Called when the Firestore listener reports an error.
     * @return The listener registration, which can be removed to stop listening.
     */
    fun listenForImages(
        onUpdate: (List<Image>) -> Unit,
        onError: (Exception) -> Unit = {}
    ): ListenerRegistration = imageRef.listenForDecodedDocuments(::imageFromDocument, onUpdate, onError)

    /**
     * Observes images belonging to a campsite.
     *
     * @param campsiteId The campsite document ID.
     * @param onUpdate Called with the current data after it loads or changes.
     * @param onError Called when the Firestore listener reports an error.
     * @return The listener registration, which can be removed to stop listening.
     */
    fun listenForCampsiteImages(
        campsiteId: String,
        onUpdate: (List<Image>) -> Unit,
        onError: (Exception) -> Unit = {}
    ): ListenerRegistration = imageRef.whereEqualTo("campsiteId", campsiteId)
        .listenForDecodedDocuments(::imageFromDocument, onUpdate, onError)

    /**
     * Converts a Firestore document into an image using its document ID.
     *
     * @param document The Firestore document to convert.
     * @return The decoded image, or `null` if conversion fails.
     */
    private fun imageFromDocument(document: DocumentSnapshot): Image? =
        document.toObject(Image::class.java)?.copy(id = document.id)

    private val cacheListener = imageRef.addSnapshotListener { snapshot, error ->
        if (error != null) {
            return@addSnapshotListener
        }

        _images.clear()

        snapshot?.documents?.forEach { document ->
            val image = imageFromDocument(document)
            if (image != null) {
                _images.add(image)
            }
        }

    }

    /**
     * Removes the repository's compatibility cache listener.
     */
    override fun close() = cacheListener.remove()
}

// The following class was added using OpenAI, Codex, "Implement US 01.08.02: add, update,
// and remove profile images stored as Firestore data URLs", 2026-11-22.
/**
 * Saves and observes the one image record associated with a profile.
 *
 * This repository intentionally observes a single document rather than maintaining an image
 * collection cache.
 *
 * @property imageRef The Firestore collection containing all image records.
 */
class ProfileImageRepo {
    private val imageRef = Firebase.firestore.collection("images")

    // The following block was added using OpenAI, Codex, "Implement US 01.08.02: add, update,
    // and remove profile images stored as Firestore data URLs", 2026-11-22.
    /** Utilities for constructing and recognizing profile image records. */
    companion object {
        /** Prefix used for the deterministic Firestore document ID of a profile image. */
        const val PROFILE_IMAGE_PREFIX = "profile_"

        // The following function was added using OpenAI, Codex, "Implement US 01.08.02: add, update,
        // and remove profile images stored as Firestore data URLs", 2026-11-22.
        /**
         * Returns the deterministic image document ID for a profile.
         *
         * @param profileId The profile document ID.
         * @return The matching profile image document ID.
         */
        fun profileImageId(profileId: String): String = "$PROFILE_IMAGE_PREFIX$profileId"

        // The following function was added using OpenAI, Codex, "Implement US 01.08.02: add, update,
        // and remove profile images stored as Firestore data URLs", 2026-11-22.
        /**
         * Returns whether an image record follows the profile-image convention.
         *
         * @param image The image record to inspect.
         * @return `true` when the record has a profile ID and no campsite association.
         */
        fun isProfileImage(image: Image): Boolean =
            image.id.startsWith(PROFILE_IMAGE_PREFIX) && image.campsiteId.isBlank()

        // The following function was added using OpenAI, Codex, "Implement US 01.08.02: add, update,
        // and remove profile images stored as Firestore data URLs", 2026-11-22.
        /**
         * Creates the canonical image record stored for a profile.
         *
         * @param profileId The profile document ID that owns the image.
         * @param dataUrl The JPEG image encoded as a data URL.
         * @return The Firestore-ready profile image record.
         */
        fun profileImageRecord(profileId: String, dataUrl: String): Image = Image(
            id = profileImageId(profileId),
            uploaderId = profileId,
            campsiteId = "",
            description = "Profile picture",
            url = dataUrl
        )
    }

    // The following function was added using OpenAI, Codex, "Implement US 01.08.02: add, update,
    // and remove profile images stored as Firestore data URLs", 2026-11-22.
    /**
     * Creates or replaces a profile's image record.
     *
     * @param profileId The profile document ID that owns the image.
     * @param dataUrl The JPEG image encoded as a data URL.
     * @param onComplete Called with `null` on success or the error on failure.
     */
    fun setProfileImage(
        profileId: String,
        dataUrl: String,
        onComplete: (Exception?) -> Unit
    ) {
        val image = profileImageRecord(profileId, dataUrl)
        imageRef.document(image.id).set(image)
            .addOnSuccessListener { onComplete(null) }
            .addOnFailureListener { error -> onComplete(error) }
    }

    // The following function was added using OpenAI, Codex, "Implement US 01.08.02: add, update,
    // and remove profile images stored as Firestore data URLs", 2026-11-22.
    /**
     * Deletes a profile's image record, including when that record does not exist.
     *
     * @param profileId The profile document ID that owns the image.
     * @param onComplete Called with `null` on success or the error on failure.
     */
    fun removeProfileImage(profileId: String, onComplete: (Exception?) -> Unit) {
        imageRef.document(profileImageId(profileId)).delete()
            .addOnSuccessListener { onComplete(null) }
            .addOnFailureListener { error -> onComplete(error) }
    }

    // The following function was added using OpenAI, Codex, "Implement US 01.08.02: add, update,
    // and remove profile images stored as Firestore data URLs", 2026-11-22.
    /**
     * Observes one profile image document.
     *
     * @param profileId The profile document ID whose image should be observed.
     * @param onUpdate Called with the decoded image, or `null` when the document is absent.
     * @param onError Called when the Firestore listener reports an error.
     * @return The listener registration, which can be removed to stop listening.
     */
    fun listenForProfileImage(
        profileId: String,
        onUpdate: (Image?) -> Unit,
        onError: (Exception) -> Unit = {}
    ): ListenerRegistration = imageRef.document(profileImageId(profileId))
        .addSnapshotListener { document, error ->
            if (error != null) {
                onError(error)
                return@addSnapshotListener
            }

            val image = document?.let { snapshot ->
                snapshot.takeIf { it.exists() }
                    ?.toObject(Image::class.java)
                    ?.copy(id = snapshot.id)
            }
            onUpdate(image)
        }

    // The following function was added using OpenAI, Codex, "Implement US 01.08.02: add, update,
    // and remove profile images stored as Firestore data URLs", 2026-11-22.
    /**
     * Retrieves the image associated with a profile from Firestore.
     *
     * @param profileId The ID of the profile whose image should be retrieved.
     * @param onComplete Called with the Image and null on success,
     * or null and an Exception on failure.
     */
    fun getProfileImage(
        profileId: String,
        onComplete: (Image?, Exception?) -> Unit
    ) {
        imageRef.document(profileImageId(profileId)).get()
            .addOnSuccessListener { document ->
                val image = if (document.exists()) {
                    document.toObject(Image::class.java)
                        ?.copy(id = document.id)
                } else {
                    null
                }
                onComplete(image, null)
            }
            .addOnFailureListener { error ->
                onComplete(null, error)
            }
    }
}

// The following class was added using OpenAI, Codex, "Add campsite image uploads to owner listings", 2026-11-26.
/**
 * Saves and observes the primary image displayed for a campsite listing.
 *
 * This repository observes a single deterministic image document so owner-list cards do not
 * create a collection-wide image listener.
 */
class CampsiteListingImageRepo {
    private val imageRef = Firebase.firestore.collection("images")

    // The following block was added using OpenAI, Codex, "Add campsite image uploads to owner listings", 2026-11-26.
    /** Utilities for the one primary image shown on an owner campsite card. */
    companion object {
        /** Prefix used for the deterministic Firestore document ID of a campsite listing image. */
        const val CAMPSITE_LISTING_IMAGE_PREFIX = "campsite_"

        /** Description stored with a campsite listing image. */
        const val CAMPSITE_LISTING_IMAGE_DESCRIPTION = "Campsite listing image"

        // The following function was added using OpenAI, Codex, "Add campsite image uploads to owner listings", 2026-11-26.
        /**
         * Returns the deterministic image document ID for a campsite.
         *
         * @param campsiteId The campsite document ID.
         * @return The matching primary-image document ID.
         */
        fun campsiteImageId(campsiteId: String): String = "$CAMPSITE_LISTING_IMAGE_PREFIX$campsiteId"

        // The following function was added using OpenAI, Codex, "Add campsite image uploads to owner listings", 2026-11-26.
        /**
         * Creates the Firestore record for a campsite's primary listing image.
         *
         * @param campsiteId The campsite document ID.
         * @param uploaderId The owner profile document ID.
         * @param dataUrl The encoded JPEG data URL.
         * @return The Firestore-ready image record.
         */
        fun campsiteImageRecord(campsiteId: String, uploaderId: String, dataUrl: String): Image =
            Image(
                id = campsiteImageId(campsiteId),
                campsiteId = campsiteId,
                uploaderId = uploaderId,
                description = CAMPSITE_LISTING_IMAGE_DESCRIPTION,
                url = dataUrl
            )
    }

    // The following function was added using OpenAI, Codex, "Add campsite image uploads to owner listings", 2026-11-26.
    /**
     * Creates or replaces a campsite listing image.
     *
     * @param campsiteId The campsite document ID.
     * @param uploaderId The owner profile document ID.
     * @param dataUrl The bounded encoded JPEG data URL.
     * @param onComplete Called with `null` on success or the save error on failure.
     */
    fun setCampsiteImage(
        campsiteId: String,
        uploaderId: String,
        dataUrl: String,
        onComplete: (Exception?) -> Unit
    ) {
        val image = campsiteImageRecord(campsiteId, uploaderId, dataUrl)
        imageRef.document(image.id).set(image)
            .addOnSuccessListener { onComplete(null) }
            .addOnFailureListener { error -> onComplete(error) }
    }

    // The following function was added using OpenAI, Codex, "Add campsite image uploads to owner listings", 2026-11-26.
    /**
     * Observes the one primary listing image for a campsite.
     *
     * @param campsiteId The campsite document ID.
     * @param onUpdate Receives the image or `null` if one is not stored.
     * @param onError Receives Firestore listener errors.
     * @return The listener registration to remove when the card leaves composition.
     */
    fun listenForCampsiteImage(
        campsiteId: String,
        onUpdate: (Image?) -> Unit,
        onError: (Exception) -> Unit = {}
    ): ListenerRegistration = imageRef.document(campsiteImageId(campsiteId))
        .addSnapshotListener { document, error ->
            if (error != null) {
                onError(error)
                return@addSnapshotListener
            }

            val image = document?.takeIf { it.exists() }
                ?.toObject(Image::class.java)
                ?.copy(id = document.id)
            onUpdate(image)
        }
}
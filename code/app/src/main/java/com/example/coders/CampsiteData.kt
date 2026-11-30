/**
 * Defines the Campsite model and CampsiteRepo, which stores campsites in Firestore and
 * provides search and owner-scoped live queries.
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


/** Separator used to append rules to a campsite description. */
const val CAMPSITE_RULES_MARKER = "\n\nRules: "


/**
 * Represents a campsite.
 *
 * Necessary properties to make a campsite instance:
 * @property name The name of the campsite. Necessary to make a campsite instance.
 * @property location The location of the campsite. Necessary to make a campsite instance
 * @property description A description of the campsite. Necessary to make a campsite instance
 * @property capacity The capacity of the campsite. Necessary to make a campsite instance
 * @property mapLocation The visual map location of the campsite. Necessary to make a campsite instance
 * @property campOwner The camp owner of the campsite. Necessary to make a campsite instance
 * @property campOwnerId The id of the camp owner of the campsite. Necessary to make a campsite instance
 *
 * Unnecessary properties to make a campsite instance:
 * @property rating The rating of the campsite. UnNecessary to make a campsite instance
 * @property images A list of images associated with the campsite. UnNecessary to make a campsite instance
 * @property tags A list of tags associated with the campsite. UnNecessary to make a campsite instance
 * @property waitlist A list of waitlists for the campsite. UnNecessary to make a campsite instance
 * @property reservations A list of reservations for the campsite. UnNecessary to make a campsite instance
 * @property notifications A list of notifications for the campsite. UnNecessary to make a campsite instance
 * @property qr The QR code associated with the campsite. UnNecessary to make a campsite instance
 * @property id The id of the campsite. UnNecessary to make a campsite instance
 */

data class Campsite(
    var name: String = "",
    var location: String = "",
    var description: String = "",
    var capacity: Int = 0,
    var mapLocation: String = "",
    val campOwner: Profile = Profile(),
    var rating: Double? = null,

    var images: List<Image> = emptyList(),
    var tags: List<String> = emptyList(),

    val waitlist: List<Waitlist> = emptyList(),
    val reservations: List<Reservation> = emptyList(),
    val notifications: List<Notification> = emptyList(),
    val qr: String = "",
    val id: String = UUID.randomUUID().toString(),
    val campOwnerId: String = "",
    /** Sum of all reservation ratings, used to calculate [rating] without reading every reservation. */
    val ratingTotal: Int = 0,
    /** Number of reservations that have submitted a rating. */
    val ratingCount: Int = 0
)


/**
 * Provides campsite storage, search, and owner-scoped live queries.
 *
 * @property _campsites A list of campsites.
 * @property campsiteRef The reference to the campsites collection in the database.
 * @property db The database.
 */
class CampsiteRepo : AutoCloseable {
    private val db = Firebase.firestore
    private val campsiteRef = db.collection("campsites")

    private val _campsites = mutableStateListOf<Campsite>()

    /**
     * Filters campsites currently loaded in the compatibility cache.
     *
     * @param location The campsite location to match.
     * @param date The date to match.
     * @param guests The guest capacity to match.
     * @return The matching campsites.
     */
    fun searchCampsites(
        location: String = "",
        date: String = "",
        guests: Int = 0
    ): List<Campsite> {
        return filterCampsites(_campsites, location, date, guests)
    }

    /**
     * Returns all campsites currently loaded from Firestore.
     *
     * @return All campsites currently loaded by the repository.
     */
    fun getAllCampsites(): List<Campsite> {
        return _campsites.toList()
    }

    /**
     * Fetches the current campsite collection once.
     *
     * @param onComplete Called with the result and no error, or `null` and the error.
     */
    fun getAllCampsites(onComplete: (List<Campsite>?, Exception?) -> Unit) {
        campsiteRef.get()
            .addOnSuccessListener { snapshot ->
                onComplete(snapshot.documents.mapNotNull(::campsiteFromDocument), null)
            }
            .addOnFailureListener { error -> onComplete(null, error) }
    }

    /**
     * Fetches one campsite by its stable document ID.
     *
     * @param id The stable document ID.
     * @param onComplete Called with the result and no error, or `null` and the error.
     */
    fun getCampsiteById(id: String, onComplete: (Campsite?, Exception?) -> Unit) {
        campsiteRef.document(id).get()
            .addOnSuccessListener { document -> onComplete(campsiteFromDocument(document), null) }
            .addOnFailureListener { error -> onComplete(null, error) }
    }

    /**
     * Observes campsite changes. The returned handle should be removed when no longer needed.
     *
     * @param onUpdate Called with the current data after it loads or changes.
     * @param onError Called when the Firestore listener reports an error.
     * @return The listener registration, which can be removed to stop listening.
     */
    fun listenForCampsites(
        onUpdate: (List<Campsite>) -> Unit,
        onError: (Exception) -> Unit = {}
    ): ListenerRegistration = campsiteRef.listenForDecodedDocuments(::campsiteFromDocument, onUpdate, onError)

    /**
     * Observes campsites registered to one owner.
     *
     * @param ownerId The owner profile ID.
     * @param onUpdate Called with the current data after it loads or changes.
     * @param onError Called when the Firestore listener reports an error.
     * @return The listener registration, which can be removed to stop listening.
     */
    fun listenForOwnerCampsites(
        ownerId: String,
        onUpdate: (List<Campsite>) -> Unit,
        onError: (Exception) -> Unit = {}
    ): ListenerRegistration = campsiteRef.whereEqualTo("campOwnerId", ownerId)
        .listenForDecodedDocuments(::campsiteFromDocument, onUpdate, onError)

    /**
     * Gets all the camp sites for a particular owner.
     *
     * @param owner The campsite owner whose campsites should be returned.
     * @return The matching campsites.
     */
    fun getCampsitesByOwner(owner: Profile): List<Campsite> {
        return _campsites.filter {
            (it.campOwnerId.ifBlank { if (it.campOwner.hasStoredIdentity()) it.campOwner.id else "" }) == owner.id
        }
    }

    /**
     * Fetches an owner's campsites once using the stable owner profile ID.
     *
     * @param ownerId The owner profile ID.
     * @param onComplete Called with the result and no error, or `null` and the error.
     */
    fun getCampsitesByOwner(
        ownerId: String,
        onComplete: (List<Campsite>?, Exception?) -> Unit
    ) {
        campsiteRef.whereEqualTo("campOwnerId", ownerId).get()
            .addOnSuccessListener { snapshot ->
                onComplete(snapshot.documents.mapNotNull(::campsiteFromDocument), null)
            }
            .addOnFailureListener { error -> onComplete(null, error) }
    }

    /**
     * Adds a campsite to the repository.
     *
     * @param campsite The campsite record to save or add.
     * @param onComplete Called with `null` on success or the error on failure.
     */
    fun addCampsite(campsite: Campsite, onComplete: (Exception?) -> Unit = {}) {

        val record = campsite.copy(
            campOwnerId = campsiteOwnerId(campsite),
            qr = campsite.qr.ifBlank { "coders://campsite/${campsite.id}" }
        )
        campsiteRef.document(record.id).set(record)
            .addOnSuccessListener { onComplete(null) }
            .addOnFailureListener { error -> onComplete(error) }
    }

    // The following function was added using OpenAI, Codex, "Implement US 02.01.01: register campsites with required details, an optional encoded image, and tags", 2026-11-25.
    /**
     * Atomically registers a campsite and, when supplied, its one optional image record.
     *
     * Keeping encoded image data in the `images` collection prevents it from approaching the
     * Firestore document-size limit for the campsite itself.
     *
     * @param campsite The campsite record to register.
     * @param imageDataUrl The optional bounded image data URL selected by the owner.
     * @param onComplete Called once with `null` on success or the write error on failure.
     */
    fun registerCampsite(
        campsite: Campsite,
        imageDataUrl: String? = null,
        onComplete: (Exception?) -> Unit = {}
    ) {
        val record = campsite.copy(
            campOwnerId = campsiteOwnerId(campsite),
            images = emptyList()
        )
        val batch = db.batch()
        batch.set(campsiteRef.document(record.id), record)
        if (imageDataUrl != null) {
            val image = campsiteImageRecord(record.id, record.campOwnerId, imageDataUrl)
            batch.set(db.collection("images").document(image.id), image)
        }
        batch.commit()
            .addOnSuccessListener { onComplete(null) }
            .addOnFailureListener { error -> onComplete(error) }
    }

    /**
     * Updates a campsite in the repository.
     *
     * @param oldCampsite The existing campsite, used to preserve its ID.
     * @param updatedCampsite The updated campsite data to save.
     */
    fun updateCampsite(oldCampsite: Campsite, updatedCampsite: Campsite) {
        updateCampsite(updatedCampsite.copy(id = oldCampsite.id))
    }

    /**
     * Updates a campsite without changing its document ID.
     *
     * @param campsite The campsite record to update.
     * @param onComplete Called with `null` on success or the error on failure.
     */
    fun updateCampsite(campsite: Campsite, onComplete: (Exception?) -> Unit = {}) {
        val record = campsite.copy(
            campOwnerId = campsiteOwnerId(campsite)
        )
        campsiteRef.document(campsite.id).update(
            mapOf(
                "name" to campsite.name,
                "location" to campsite.location,
                "description" to campsite.description,
                "capacity" to campsite.capacity,
                "mapLocation" to campsite.mapLocation,
                "tags" to campsite.tags
            )
        )
            .addOnSuccessListener { onComplete(null) }
            .addOnFailureListener { error -> onComplete(error) }
    }

    /**
     * Deletes a campsite from the repository.
     *
     * @param campsite The campsite record to delete.
     * @param onComplete Called with `null` on success or the error on failure.
     */
    fun deleteCampsite(campsite: Campsite, onComplete: (Exception?) -> Unit = {}) {
        deleteCampsite(campsite.id, onComplete)
    }

    /**
     * Deletes a campsite by its document ID.
     *
     * @param id The stable document ID.
     * @param onComplete Called with `null` on success or the error on failure.
     */
    fun deleteCampsite(id: String, onComplete: (Exception?) -> Unit = {}) {
        campsiteRef.document(id).delete()
            .addOnSuccessListener { onComplete(null) }
            .addOnFailureListener { error -> onComplete(error) }
    }

    /**
     * Converts a Firestore document into a campsite using its document ID.
     *
     * @param document The Firestore document to convert.
     * @return The decoded campsite, or `null` if conversion fails.
     */
    private fun campsiteFromDocument(document: DocumentSnapshot): Campsite? =
        document.toObject(Campsite::class.java)?.let { campsite ->
            campsite.copy(
                id = document.id,
                campOwnerId = campsiteOwnerId(campsite)
            )
        }

    /**
     * Returns the campsite owner ID without using placeholder profile IDs.
     *
     * @param campsite The campsite whose owner ID should be returned.
     * @return The camp owner profile ID, or an empty string when unavailable.
     */
    fun campsiteOwnerId(campsite: Campsite): String =
        campsite.campOwnerId.ifBlank {
            if (campsite.campOwner.hasStoredIdentity()) campsite.campOwner.id else ""
        }

    private val cacheListener = campsiteRef.addSnapshotListener { snapshot, error ->
        if (error != null) {
            return@addSnapshotListener
        }

        _campsites.clear()

        snapshot?.documents?.forEach { document ->
            val campsite = campsiteFromDocument(document)
            if (campsite != null) {
                _campsites.add(campsite)
            }
        }

    }

    /**
     * Removes the repository's compatibility cache listener.
     */
    override fun close() = cacheListener.remove()
}

// The following messages and functions were added using Anthropic, Claude Code, "Implement
// US 02.11.01: require entrants to acknowledge campsite rules and policies before confirming a
// reservation", 2026-11-28.
/**
 * Returns the rules and policies section of this campsite, or an empty string if it has none.
 *
 * Registration and editing store rules inside [Campsite.description] after a `"Rules: "`
 * marker, so the last such section is the current one.
 */
fun Campsite.rulesAndPolicies(): String =
    description.substringAfterLast(CAMPSITE_RULES_MARKER, "").trim()
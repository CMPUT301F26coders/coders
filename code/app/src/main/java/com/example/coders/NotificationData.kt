/**
 * Defines the Notification model and NotificationRepo, which stores notifications in Firestore.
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
 * Represents a notification.
 *
 * @property title The title of the notification.
 * @property content The content of the notification.
 * @property date The date of the notification.
 * @property id Stable notification document ID.
 * @property recipientId Recipient profile document ID.
 * @property senderId Sender profile document ID.
 */
data class Notification (
    val title : String = "",
    val content : String = "",
    val date : String = "",
    val id: String = UUID.randomUUID().toString(),
    val recipientId: String = "",
    val senderId: String = "",
    val sendGroupId: String = ""
)


/**
 * Represents a repository of notification.
 *
 * @property _notifications A list of notification.
 * @property notificationRef The reference to the notification collection in the database.
 * @property db The database.
 */
class NotificationRepo : AutoCloseable {
    private val db = Firebase.firestore
    private val notificationRef = db.collection("notification")

    private val _notifications = mutableStateListOf<Notification>()

    /**
     * Adds a notification to the repository.
     *
     * @param notification The notification record to save or add.
     * @param onComplete Called with `null` on success or the error on failure.
     */
    fun addNotification(notification: Notification, onComplete: (Exception?) -> Unit = {}) {
        notificationRef.document(notification.id).set(notification)
            .addOnSuccessListener { onComplete(null) }
            .addOnFailureListener { error -> onComplete(error) }
    }

    /**
     * Updates a notification record by its stable ID.
     *
     * @param notification The notification record to update.
     * @param onComplete Called with `null` on success or the error on failure.
     */
    fun updateNotification(notification: Notification, onComplete: (Exception?) -> Unit = {}) {
        notificationRef.document(notification.id).set(notification)
            .addOnSuccessListener { onComplete(null) }
            .addOnFailureListener { error -> onComplete(error) }
    }

    /**
     * Returns notifications currently loaded by the compatibility listener.
     *
     * @return The notifications currently loaded by the repository.
     */
    fun getAllNotifications(): List<Notification> = _notifications.toList()

    /**
     * Loads notifications addressed to one profile.
     *
     * @param userId The profile ID whose notifications should be returned.
     * @param onComplete Called with the result and no error, or `null` and the error.
     */
    fun getNotificationsForUser(userId: String, onComplete: (List<Notification>?, Exception?) -> Unit) {
        notificationRef.whereEqualTo("recipientId", userId).get()
            .addOnSuccessListener { snapshot ->
                onComplete(snapshot.documents.mapNotNull(::notificationFromDocument), null)
            }
            .addOnFailureListener { error -> onComplete(null, error) }
    }

    /**
     * Observes notifications addressed to one profile.
     *
     * @param userId The profile ID whose notifications should be returned.
     * @param onUpdate Called with the current data after it loads or changes.
     * @param onError Called when the Firestore listener reports an error.
     * @return The listener registration, which can be removed to stop listening.
     */
    fun listenForUserNotifications(
        userId: String,
        onUpdate: (List<Notification>) -> Unit,
        onError: (Exception) -> Unit = {}
    ): ListenerRegistration = notificationRef.whereEqualTo("recipientId", userId)
        .listenForDecodedDocuments(::notificationFromDocument, onUpdate, onError)

    /**
     * Observes every notification for the administrator's notification log.
     *
     * @param onUpdate Called with the current data after it loads or changes.
     * @param onError Called when the Firestore listener reports an error.
     * @return The listener registration, which can be removed to stop listening.
     */
    fun listenForAllNotifications(
        onUpdate: (List<Notification>) -> Unit,
        onError: (Exception) -> Unit = {}
    ): ListenerRegistration = notificationRef.listenForDecodedDocuments(::notificationFromDocument, onUpdate, onError)

    /**
     * Observes notifications sent by one profile, for the owner's sent log.
     *
     * @param senderId The sender profile ID.
     * @param onUpdate Called with the current data after it loads or changes.
     * @param onError Called when the Firestore listener reports an error.
     * @return The listener registration, which can be removed to stop listening.
     */
    fun listenForSentNotifications(
        senderId: String,
        onUpdate: (List<Notification>) -> Unit,
        onError: (Exception) -> Unit = {}
    ): ListenerRegistration = notificationRef.whereEqualTo("senderId", senderId)
        .listenForDecodedDocuments(::notificationFromDocument, onUpdate, onError)

    /**
     * Deletes a notification by its stable ID.
     *
     * @param id The stable document ID.
     * @param onComplete Called with `null` on success or the error on failure.
     */
    fun deleteNotification(id: String, onComplete: (Exception?) -> Unit = {}) {
        notificationRef.document(id).delete()
            .addOnSuccessListener { onComplete(null) }
            .addOnFailureListener { error -> onComplete(error) }
    }

    /**
     * Converts a Firestore document into a notification using its document ID.
     *
     * @param document The Firestore document to convert.
     * @return The decoded notification, or `null` if conversion fails.
     */
    private fun notificationFromDocument(document: DocumentSnapshot): Notification? =
        document.toObject(Notification::class.java)?.copy(id = document.id)

    private val cacheListener = notificationRef.addSnapshotListener { snapshot, error ->
        if (error != null) {
            return@addSnapshotListener
        }

        _notifications.clear()

        snapshot?.documents?.forEach { document ->
            val notification = notificationFromDocument(document)
            if (notification != null) {
                _notifications.add(notification)
            }
        }

    }

    /**
     * Removes the repository's compatibility cache listener.
     */
    override fun close() = cacheListener.remove()
}
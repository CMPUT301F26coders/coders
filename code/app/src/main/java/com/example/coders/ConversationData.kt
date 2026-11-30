/**
 * Defines the Message and Conversation models and ConversationRepo, which stores chats
 * between profiles in Firestore.
 *
 * Outstanding issues: None known.
 */

package com.example.coders

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.Exclude
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.firestore
import java.util.UUID


/**
 * Represents a message.
 *
 * @property senderType Sender profile type stored as a Firestore-safe string.
 * @property senderId Sender profile document ID.
 * @property senderName Sender display name.
 * @property senderEmail Sender email.
 * @property senderPhone Sender phone number.
 * @property sender Reconstructed sender profile for app display.
 * @property content The content of the message.
 * @property date The date of the message.
 */
data class Message (
    val senderType: String = "User",
    val senderId: String = "",
    val senderName: String = "",
    val senderEmail: String = "",
    val senderPhone: String = "",
    val content : String = "",
    val date : String = ""
) {
    /**
     * Creates a message from an app profile while storing sender fields in Firestore-safe form.
     *
     * @param sender The sender profile.
     * @param content The content of the message.
     * @param date The date of the message.
     */
    constructor(sender: Profile, content: String, date: String) : this(
        senderType = sender.type,
        senderId = sender.id,
        senderName = sender.name,
        senderEmail = sender.email,
        senderPhone = sender.phone,
        content = content,
        date = date
    )

    /**
     * Reconstructs the sender profile from the scalar fields stored with the message.
     *
     * @return The sender profile.
     */
    @get:Exclude
    val sender: Profile
        get() = Profile(
            name = senderName,
            email = senderEmail,
            phone = senderPhone,
            id = senderId,
            type = senderType
        )
}

/**
 * Represents a chat between two profiles.
 *
 * @property messages A list of messages in the chat.
 * @property campOwner The camp owner of the chat.
 * @property entrant The entrant of the chat.
 * @property campsite The campsite details captured with the chat.
 * @property campOwnerId Camp owner profile document ID.
 * @property entrantId Entrant profile document ID.
 * @property campsiteId Campsite document ID.
 * @property participantIds Profile document IDs participating in the chat.
 * @property id The unique identifier of the conversation.
 */
data class Conversation (
    val messages : List<Message> = emptyList(),
    val campOwner : Profile = Profile(),
    val entrant : Profile = Profile(),
    val id: String = UUID.randomUUID().toString(),
    val campsite: Campsite = Campsite(),
    val campOwnerId: String = "",
    val entrantId: String = "",
    val campsiteId: String = "",
    val participantIds: List<String> = emptyList()
)

/**
 * Represents a repository of conversations.
 *
 * @property conversationRef The reference to the conversation collection in the database.
 * @property db The database.
 */
class ConversationRepo {
    private val db = Firebase.firestore
    private val conversationRef = db.collection("conversation")

    /**
     * Adds a conversation to the repository.
     *
     * @param conversation The conversation record to save or add.
     * @param onComplete Called with `null` on success or the error on failure.
     */
    fun addConversation(conversation: Conversation, onComplete: (Exception?) -> Unit = {}) {
        val record = withParticipantIds(conversation)
        conversationRef.document(record.id).set(record)
            .addOnSuccessListener { onComplete(null) }
            .addOnFailureListener { error -> onComplete(error) }
    }

    /**
     * Replaces a conversation while preserving its stable ID.
     *
     * @param conversation The conversation record to update.
     * @param onComplete Called with `null` on success or the error on failure.
     */
    fun updateConversation(conversation: Conversation, onComplete: (Exception?) -> Unit = {}) {
        val record = withParticipantIds(conversation)
        conversationRef.document(record.id).set(record)
            .addOnSuccessListener { onComplete(null) }
            .addOnFailureListener { error -> onComplete(error) }
    }

    /**
     * Appends a message to the conversation's message array.
     *
     * @param conversationId The conversation document ID.
     * @param message The message record to save or add.
     * @param onComplete Called with `null` on success or the error on failure.
     */
    fun addMessage(
        conversationId: String,
        message: Message,
        onComplete: (Exception?) -> Unit = {}
    ) {
        conversationRef.document(conversationId)
            .update("messages", FieldValue.arrayUnion(message))
            .addOnSuccessListener { onComplete(null) }
            .addOnFailureListener { error -> onComplete(error) }
    }

    /**
     * Fetches one conversation by its stable document ID.
     *
     * @param id The stable document ID.
     * @param onComplete Called with the result and no error, or `null` and the error.
     */
    fun getConversationById(id: String, onComplete: (Conversation?, Exception?) -> Unit) {
        conversationRef.document(id).get()
            .addOnSuccessListener { document -> onComplete(conversationFromDocument(document), null) }
            .addOnFailureListener { error -> onComplete(null, error) }
    }

    /**
     * Fetches all conversations once, for administrative message-log review.
     *
     * @param onComplete Called with the result and no error, or `null` and the error.
     */
    fun getAllConversations(onComplete: (List<Conversation>?, Exception?) -> Unit) {
        conversationRef.get()
            .addOnSuccessListener { snapshot ->
                onComplete(snapshot.documents.mapNotNull(::conversationFromDocument), null)
            }
            .addOnFailureListener { error -> onComplete(null, error) }
    }

    /**
     * Observes conversations for a participant; the caller should remove the returned handle.
     *
     * @param userId The profile ID whose notifications or conversations should be returned.
     * @param onUpdate Called with the current data after it loads or changes.
     * @param onError Called when the Firestore listener reports an error.
     * @return The listener registration, which can be removed to stop listening.
     */
    fun listenForUserConversations(
        userId: String,
        onUpdate: (List<Conversation>) -> Unit,
        onError: (Exception) -> Unit = {}
    ): ListenerRegistration = conversationRef.whereArrayContains("participantIds", userId)
        .listenForDecodedDocuments(::conversationFromDocument, onUpdate, onError)

    /**
     * Observes all conversations for the administrator's message log.
     *
     * @param onUpdate Called with the current data after it loads or changes.
     * @param onError Called when the Firestore listener reports an error.
     * @return The listener registration, which can be removed to stop listening.
     */
    fun listenForAllConversations(
        onUpdate: (List<Conversation>) -> Unit,
        onError: (Exception) -> Unit = {}
    ): ListenerRegistration = conversationRef.listenForDecodedDocuments(::conversationFromDocument, onUpdate, onError)

    /**
     * Observes a single conversation for real-time message updates.
     *
     * @param conversationId The conversation document ID.
     * @param onUpdate Called with the current data after it loads or changes.
     * @param onError Called when the Firestore listener reports an error.
     * @return The listener registration, which can be removed to stop listening.
     */
    fun listenForConversation(
        conversationId: String,
        onUpdate: (Conversation?) -> Unit,
        onError: (Exception) -> Unit = {}
    ): ListenerRegistration = conversationRef.document(conversationId).addSnapshotListener { document, error ->
        if (error != null) onError(error) else onUpdate(document?.let(::conversationFromDocument))
    }

    /**
     * Deletes a conversation by document ID.
     *
     * @param id The stable document ID.
     * @param onComplete Called with `null` on success or the error on failure.
     */
    fun deleteConversation(id: String, onComplete: (Exception?) -> Unit = {}) {
        conversationRef.document(id).delete()
            .addOnSuccessListener { onComplete(null) }
            .addOnFailureListener { error -> onComplete(error) }
    }

    /**
     * Fills missing relationship IDs from the conversation's participant details.
     *
     * @param conversation The conversation record to save or add.
     * @return The conversation with its relationship IDs filled.
     */
    private fun withParticipantIds(conversation: Conversation): Conversation = conversation.copy(
        campOwnerId = conversation.campOwnerId.ifBlank {
            if (conversation.campOwner.hasStoredIdentity()) conversation.campOwner.id else ""
        },
        entrantId = conversation.entrantId.ifBlank {
            if (conversation.entrant.hasStoredIdentity()) conversation.entrant.id else ""
        },
        campsiteId = conversation.campsiteId.ifBlank {
            if (conversation.campsite.name.isNotBlank()) conversation.campsite.id else ""
        },
        participantIds = (conversation.participantIds + conversation.campOwnerId + conversation.entrantId +
                (if (conversation.campOwner.hasStoredIdentity()) conversation.campOwner.id else "") +
                (if (conversation.entrant.hasStoredIdentity()) conversation.entrant.id else ""))
            .filter(String::isNotBlank)
            .distinct()
    )

    /**
     * Converts a Firestore document into a conversation using its document ID.
     *
     * @param document The Firestore document to convert.
     * @return The decoded conversation, or `null` if conversion fails.
     */
    private fun conversationFromDocument(document: DocumentSnapshot): Conversation? =
        document.toObject(Conversation::class.java)?.copy(id = document.id)


    /**
     * Creates a conversation between the campsite owner and each entrant
     * associated with a reservation.
     *
     * @param reservation The reservation to create a conversation for
     */
    fun createConversationsForReservation(
        reservation: Reservation
    ) {
        if (reservation.campOwnerId.isBlank() ||
            reservation.campsiteId.isBlank() ||
            reservation.entrantIds.isEmpty()
        ) {
            return
        }

        if (reservation.status != ReservationStatus.Active &&
            reservation.status != ReservationStatus.Past
        ) {
            return
        }

        reservation.entrantIds
            .filter { it.isNotBlank() }
            .distinct()
            .forEach { entrantId ->

                val conversationId = "${reservation.id}_${entrantId}"

                val conversation = Conversation(
                    id = conversationId,
                    messages = emptyList(),
                    campOwnerId = reservation.campOwnerId,
                    entrantId = entrantId,
                    campsiteId = reservation.campsiteId,
                    participantIds = listOf(
                        reservation.campOwnerId,
                        entrantId
                    )
                )

                val document = conversationRef.document(conversationId)

                db.runTransaction { transaction ->
                    val existing = transaction.get(document)

                    if (!existing.exists()) {
                        transaction.set(document, conversation)
                    }
                }.addOnFailureListener { error ->
                    Log.e("ConversationRepo", "Failed to create conversation", error)
                }
            }
    }

}
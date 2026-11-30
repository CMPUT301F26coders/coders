/**
 * Shared Firestore query extension that decodes live listener snapshots into model objects.
 *
 * Outstanding issues: None known.
 */

package com.example.coders

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import kotlin.collections.orEmpty


/**
 * Decodes documents from a Firestore listener and forwards results or errors.
 *
 * @param decode Decodes a Firestore document into the requested value type.
 * @param onUpdate Called with the current data after it loads or changes.
 * @param onError Called when the Firestore listener reports an error.
 * @return The listener registration, which can be removed to stop listening.
 */
fun <T> Query.listenForDecodedDocuments(
    decode: (DocumentSnapshot) -> T?,
    onUpdate: (List<T>) -> Unit,
    onError: (Exception) -> Unit = {}
): ListenerRegistration = addSnapshotListener { snapshot, error ->
    if (error != null) {
        onError(error)
    } else {
        onUpdate(snapshot?.documents?.mapNotNull(decode).orEmpty())
    }
}
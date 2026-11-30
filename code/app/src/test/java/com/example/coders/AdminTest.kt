/** Tests platform-independent admin and deletion models.
 * Outstanding issues: UI authorization and persistence require instrumented tests.
 */
package com.example.coders

import com.example.coders.ui.screens.Deletion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AdminTest {
    /** Verifies that an admin profile retains its role and ID. */
    @Test
    fun adminProfile_storesRoleAndId() {
        val admin = Profile(id = "admin-123", type = "Admin")
        assertEquals("Admin", admin.type)
        assertEquals(UserRole.ADMIN, admin.role)
        assertEquals("admin-123", admin.id)
    }

    /** Verifies legacy and normal profiles do not acquire administrator privileges. */
    @Test
    fun profileRole_normalAndLegacyTypesAreNotAdmin() {
        listOf("User", "Normal", "Entrant", "CampOwner", "Campsite Owner", "").forEach { type ->
            assertEquals(UserRole.NORMAL, Profile(type = type).role)
        }
        assertEquals(UserRole.ADMIN, Profile(type = "ADMIN").role)
    }

    /** Verifies that each supported deletion record retains its audit metadata. */
    @Test
    fun deletion_storesAuditMetadata() {
        listOf("profiles", "campsites", "images", "reservationRatings", "reservationReviews").forEach { collection ->
            val deletion = Deletion(
                deletedObjectId = "object-123",
                collectionName = collection,
                reason = "Inappropriate content",
                objectDeletedBy = "admin-123",
                objectCreatedBy = "creator-123"
            )
            assertEquals("object-123", deletion.deletedObjectId)
            assertEquals(collection, deletion.collectionName)
            assertEquals("Inappropriate content", deletion.reason)
            assertEquals("admin-123", deletion.objectDeletedBy)
            assertEquals("creator-123", deletion.objectCreatedBy)
            assertNull(deletion.deletedAt)
        }
    }
}

/**
 * Tests the role and view-switching behavior of the shared UserSession.
 * Outstanding issues: assumes initializeView(Profile) and switchView(ViewMode)
 * remain the production API. Android navigation is tested separately.
 */
package com.example.coders

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Test

class UserSessionTest {
    private val normal = Profile(id = "normal-test", type = "User")
    private val admin = Profile(id = "admin-test", type = "Admin")

    @Before
    fun setUp() {
        UserSession.initializeView(normal)
    }

    @After
    fun resetSession() {
        UserSession.initializeView(normal)
    }

    @Test
    fun normalProfile_initializesWithoutAdminPrivileges() {
        assertEquals(UserRole.NORMAL, UserSession.userRole)
        assertNotEquals(ViewMode.ADMIN, UserSession.viewMode)
    }

    @Test
    fun adminProfile_initializesWithAdminPrivileges() {
        UserSession.initializeView(admin)
        assertEquals(UserRole.ADMIN, UserSession.userRole)
    }

    @Test
    fun normalProfile_canSwitchBetweenEntrantAndOwner() {
        UserSession.switchView(ViewMode.CAMP_OWNER)
        assertEquals(ViewMode.CAMP_OWNER, UserSession.viewMode)
        UserSession.switchView(ViewMode.ENTRANT)
        assertEquals(ViewMode.ENTRANT, UserSession.viewMode)
        assertEquals(UserRole.NORMAL, UserSession.userRole)
    }

    @Test
    fun normalProfile_cannotSwitchToAdmin() {
        ViewMode.entries.filter { it != ViewMode.ADMIN }.forEach { mode ->
            UserSession.switchView(mode)
            try {
                UserSession.switchView(ViewMode.ADMIN)
            } catch (_: SecurityException) {
                // Explicit rejection is also acceptable.
            }
            assertNotEquals(ViewMode.ADMIN, UserSession.viewMode)
            assertEquals(UserRole.NORMAL, UserSession.userRole)
        }
    }

    @Test
    fun adminProfile_canSwitchBetweenAllViewsWithoutLosingRole() {
        UserSession.initializeView(admin)
        ViewMode.entries.forEach { mode ->
            UserSession.switchView(mode)
            assertEquals(mode, UserSession.viewMode)
            assertEquals(UserRole.ADMIN, UserSession.userRole)
        }
    }

    @Test
    fun signingInAsNormalAfterAdmin_removesAdminPrivileges() {
        UserSession.initializeView(admin)
        UserSession.switchView(ViewMode.ADMIN)
        UserSession.initializeView(normal)
        assertEquals(UserRole.NORMAL, UserSession.userRole)
        assertNotEquals(ViewMode.ADMIN, UserSession.viewMode)
    }
}

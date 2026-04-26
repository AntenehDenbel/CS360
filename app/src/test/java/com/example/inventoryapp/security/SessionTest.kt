package com.example.inventoryapp.security

import com.example.inventoryapp.data.Role
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionTest {

    private val alice = AuthenticatedUser(id = 1, username = "alice", role = Role.ADMIN)
    private val bob = AuthenticatedUser(id = 2, username = "bob", role = Role.CLERK)

    @Test
    fun `new session has no current user`() {
        val s = Session()
        assertNull(s.current)
        assertFalse(s.isLoggedIn())
    }

    @Test
    fun `login sets the current user`() {
        val s = Session()
        s.login(alice)
        assertEquals(alice, s.current)
        assertTrue(s.isLoggedIn())
    }

    @Test
    fun `logout clears the current user`() {
        val s = Session()
        s.login(alice)
        s.logout()
        assertNull(s.current)
        assertFalse(s.isLoggedIn())
    }

    @Test
    fun `hasRole returns false when no one is logged in`() {
        val s = Session()
        assertFalse(s.hasRole(Role.CLERK))
    }

    @Test
    fun `hasRole respects the implies relationship`() {
        val s = Session()
        s.login(alice) // ADMIN
        assertTrue(s.hasRole(Role.CLERK))
        assertTrue(s.hasRole(Role.MANAGER))
        assertTrue(s.hasRole(Role.ADMIN))

        s.login(bob) // CLERK
        assertTrue(s.hasRole(Role.CLERK))
        assertFalse(s.hasRole(Role.MANAGER))
        assertFalse(s.hasRole(Role.ADMIN))
    }

    @Test
    fun `Role implies ordering is ADMIN gt MANAGER gt CLERK`() {
        assertTrue(Role.ADMIN.implies(Role.CLERK))
        assertTrue(Role.ADMIN.implies(Role.MANAGER))
        assertTrue(Role.MANAGER.implies(Role.CLERK))
        assertFalse(Role.CLERK.implies(Role.MANAGER))
        assertFalse(Role.MANAGER.implies(Role.ADMIN))
    }
}

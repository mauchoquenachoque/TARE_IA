package com.tareia.app

import org.junit.Assert.*
import org.junit.Test

class AccountIdentityTest {
    @Test fun accountKeysIgnoreCaseAndWhitespace() {
        assertEquals(accountKey("User@example.invalid"), accountKey(" user@EXAMPLE.invalid "))
    }
    @Test fun differentAccountsHaveDifferentOpaqueKeys() {
        assertNotEquals(accountKey("a@example.invalid"), accountKey("b@example.invalid"))
        assertFalse(accountKey("a@example.invalid").contains("@"))
        assertEquals(64, accountKey("a@example.invalid").length)
    }
    @Test fun legacyContextHasNoAccountKey() { assertEquals("", accountKey("")) }
}

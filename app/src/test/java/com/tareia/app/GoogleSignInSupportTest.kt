package com.tareia.app

import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import org.junit.Assert.*
import org.junit.Test

class GoogleSignInSupportTest {
    @Test fun cancellationDoesNotBlameUserOrExposeProviderMessage() {
        val message = googleSignInMessage(GetCredentialCancellationException("provider private diagnostic"))
        assertFalse(message.contains("Cancelaste", ignoreCase = true))
        assertFalse(message.contains("provider private diagnostic"))
        assertTrue(message.contains("elegir una cuenta"))
    }
    @Test fun missingCredentialDoesNotAssertDeviceHasNoGoogleAccount() {
        val message = googleSignInMessage(NoCredentialException())
        assertFalse(message.contains("No hay una cuenta"))
        assertTrue(message.contains("no pudo ofrecer"))
    }
    @Test fun unexpectedFailureDoesNotExposeCredentialDetails() {
        assertFalse(googleSignInMessage(IllegalStateException("sensitive-provider-value")).contains("sensitive-provider-value"))
    }
    @Test fun existingAccountMatchesIgnoringCase() {
        assertTrue(googleAccountMatchesProfile("Alumno@example.invalid", "alumno@example.invalid"))
    }
    @Test fun differentAccountCannotOpenLocalProfile() {
        assertFalse(googleAccountMatchesProfile("alumno@example.invalid", "otro@example.invalid"))
    }
    @Test fun absentGoogleAccountDoesNotRestoreLocalSession() {
        assertFalse(googleAccountMatchesProfile("alumno@example.invalid", null))
        assertFalse(googleAccountMatchesProfile("alumno@example.invalid", ""))
    }
    @Test fun emptyLocalProfileDoesNotAdoptAccountWithoutSignIn() {
        assertFalse(googleAccountMatchesProfile("", "alumno@example.invalid"))
        assertFalse(googleAccountMatchesProfile("", ""))
    }
}

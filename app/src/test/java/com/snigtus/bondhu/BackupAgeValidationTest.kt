package com.snigtus.dost

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupAgeValidationTest {
    @Test
    fun emptyAgeIsAcceptedForProfilesCreatedWithoutAge() {
        assertTrue(backupAccountAgeIsValid(""))
        assertTrue(backupAccountAgeIsValid("   "))
    }

    @Test
    fun providedAgeStillUsesAccountAgeValidation() {
        assertTrue(backupAccountAgeIsValid("18"))
        assertFalse(backupAccountAgeIsValid("not-an-age"))
    }
}

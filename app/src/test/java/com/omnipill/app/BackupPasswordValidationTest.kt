package com.omnipill.app

import com.omnipill.app.ui.isBackupPasswordConfirmed
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupPasswordValidationTest {
    @Test
    fun emptyPasswordAlwaysCountsAsConfirmed() {
        assertTrue(isBackupPasswordConfirmed("", ""))
        assertTrue("A stale confirmation value must not block a password-less backup", isBackupPasswordConfirmed("", "old"))
    }

    @Test
    fun nonEmptyPasswordRequiresExactMatch() {
        assertTrue(isBackupPasswordConfirmed("secret", "secret"))
        assertFalse(isBackupPasswordConfirmed("secret", ""))
        assertFalse(isBackupPasswordConfirmed("Secret", "secret"))
        assertFalse(isBackupPasswordConfirmed("secret", "secret "))
    }
}

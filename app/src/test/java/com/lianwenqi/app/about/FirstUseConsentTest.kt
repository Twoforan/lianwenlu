package com.lianwenqi.app.about

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FirstUseConsentTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun acceptanceSurvivesRestartAndIsScopedToOneLocalDirectory() {
        val directory = File(temp.root, "first-install")
        val first = FirstUseConsent(directory)
        assertFalse(first.isAccepted())
        assertFalse(directory.exists())
        assertTrue(first.accept())
        val reopened = FirstUseConsent(directory)
        assertTrue(reopened.isAccepted())
        assertTrue(reopened.accept())
        assertFalse(FirstUseConsent(temp.newFolder("other-install")).isAccepted())
    }

    @Test fun failedSaveCannotBeMistakenForConsent() {
        val store = FirstUseConsent(temp.newFile("not-a-directory"))
        assertFalse(store.accept())
        assertFalse(store.isAccepted())
    }
}

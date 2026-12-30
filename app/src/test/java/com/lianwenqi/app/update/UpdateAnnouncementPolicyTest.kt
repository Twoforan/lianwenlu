package com.lianwenqi.app.update

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateAnnouncementPolicyTest {
    @Test fun cleanInstallDoesNotLookLikeAnUpgrade() {
        assertFalse(UpdateAnnouncementPolicy.shouldShow(108, null, 1_000, 1_000))
    }

    @Test fun firstRunAfterLegacyInstallWasUpdatedShowsAnnouncement() {
        assertTrue(UpdateAnnouncementPolicy.shouldShow(108, null, 1_000, 2_000))
    }

    @Test fun missingInstallTimestampsFailClosedForFreshInstallSafety() {
        assertFalse(UpdateAnnouncementPolicy.shouldShow(108, null, 0, 2_000))
    }

    @Test fun unchangedTrackedVersionDoesNotRepeatAnnouncement() {
        assertFalse(UpdateAnnouncementPolicy.shouldShow(108, 108, 1_000, 2_000))
    }

    @Test fun higherTrackedVersionShowsExactlyForUpgrade() {
        assertTrue(UpdateAnnouncementPolicy.shouldShow(109, 108, 1_000, 2_000))
    }

    @Test fun downgradeAndInvalidVersionAreNotAnnounced() {
        assertFalse(UpdateAnnouncementPolicy.shouldShow(107, 108, 1_000, 2_000))
        assertFalse(UpdateAnnouncementPolicy.shouldShow(0, null, 1_000, 2_000))
    }
}

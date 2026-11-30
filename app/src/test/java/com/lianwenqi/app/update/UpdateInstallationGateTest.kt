package com.lianwenqi.app.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class UpdateInstallationGateTest {
    @Test fun automaticAndManualRequestsShareShortInflightWindowButUserCanRetryLater() {
        var now = 5_000L
        val gate = UpdateInstallationGate({ now })
        assertTrue(gate.claim("work", UpdateInstallationGate.Route.INSTALLER))
        assertFalse(gate.claim("work", UpdateInstallationGate.Route.INSTALLER))
        now += 1_499L
        assertFalse(gate.claim("work", UpdateInstallationGate.Route.INSTALLER))
        now += 1L
        assertTrue(gate.claim("work", UpdateInstallationGate.Route.INSTALLER))
    }

    @Test fun authorizationCanImmediatelyContinueToInstallerWithoutReopeningEither() {
        val gate = UpdateInstallationGate({ 5_000L })
        assertTrue(gate.claim("work", UpdateInstallationGate.Route.AUTHORIZATION))
        assertTrue(gate.claim("work", UpdateInstallationGate.Route.INSTALLER))
        assertFalse(gate.claim("work", UpdateInstallationGate.Route.AUTHORIZATION))
        assertFalse(gate.claim("work", UpdateInstallationGate.Route.INSTALLER))
    }

    @Test fun aNewWorkCanInstallImmediately() {
        val gate = UpdateInstallationGate({ 5_000L })
        assertTrue(gate.claim("old", UpdateInstallationGate.Route.INSTALLER))
        assertTrue(gate.claim("new", UpdateInstallationGate.Route.INSTALLER))
    }

    @Test fun concurrentRequestsClaimOnlyOneLaunch() {
        val gate = UpdateInstallationGate({ 5_000L })
        val executor = Executors.newFixedThreadPool(8)
        try {
            val start = CountDownLatch(1)
            val results = (1..8).map {
                executor.submit<Boolean> {
                    start.await(5, TimeUnit.SECONDS)
                    gate.claim("work", UpdateInstallationGate.Route.INSTALLER)
                }
            }
            start.countDown()
            assertEquals(1, results.count { it.get(5, TimeUnit.SECONDS) })
        } finally {
            executor.shutdownNow()
        }
    }
}

package com.lianwenqi.app.update

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException

/** Exercises the real platform APK parser/signature collector, including .part temporary paths. */
@RunWith(AndroidJUnit4::class)
class UpdateApkValidationTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test fun ownInstalledApkCanBeVerifiedBeforeItHasAnApkExtension() {
        val checker = UpdateChecker(context)
        val temporary = File.createTempFile("update-validation-", ".part", context.cacheDir)
        try {
            File(context.applicationInfo.sourceDir).copyTo(temporary, overwrite = true)
            checker.verifyInstallableApk(temporary)
            assertEquals(checker.currentVersionCode(), checker.archiveVersionCode(temporary))
        } finally {
            temporary.delete()
        }
    }

    @Test fun anotherPackageIsRejectedEvenWithTheSameDebugSigningKey() {
        val testApk = File(InstrumentationRegistry.getInstrumentation().context.applicationInfo.sourceDir)
        try {
            UpdateChecker(context).verifyInstallableApk(testApk)
            fail("A different package must not be installed as this app's update")
        } catch (_: IOException) {
            // Expected: package identity is checked before signer compatibility.
        }
    }

    @Test fun aTruncatedApkCannotPassPlatformValidation() {
        val temporary = File.createTempFile("update-truncated-", ".part", context.cacheDir)
        try {
            File(context.applicationInfo.sourceDir).inputStream().use { input ->
                val buffer = ByteArray(512)
                val count = input.read(buffer)
                temporary.outputStream().use { output -> output.write(buffer, 0, count.coerceAtLeast(0)) }
            }
            try {
                UpdateChecker(context).verifyInstallableApk(temporary)
                fail("A truncated APK must be rejected")
            } catch (_: IOException) {
                // Expected: PackageManager cannot parse/verify it.
            }
        } finally {
            temporary.delete()
        }
    }
}

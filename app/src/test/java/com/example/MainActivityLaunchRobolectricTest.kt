package com.example

import androidx.test.core.app.ApplicationProvider
import com.example.dhanno.firebase.ConnectionSetupHelper
import com.google.firebase.FirebaseApp
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MainActivityLaunchRobolectricTest {
    @Test
    fun `activity starts in local mode when Firebase is not configured`() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        assertTrue("The checked-in project does not include Firebase app credentials.", FirebaseApp.getApps(context).isEmpty())
        assertNotNull(Robolectric.buildActivity(MainActivity::class.java).setup().get())
        assertTrue(FirebaseApp.getApps(context).isEmpty())
        assertNull(ConnectionSetupHelper.getDefaultWebClientId(context))
    }
}

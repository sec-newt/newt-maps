package io.github.secnewt.maps.nav

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class TollChoiceTest {

    private val prefs = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("navigation", Context.MODE_PRIVATE)

    @Test
    fun `routes use toll roads until No tolls is turned on`() {
        prefs.edit().clear().commit()
        assertFalse(TollChoice.avoidTolls(prefs))
    }

    @Test
    fun `No tolls stays on once it's turned on`() {
        prefs.edit().putBoolean(TollChoice.KEY, true).commit()
        assertTrue(TollChoice.avoidTolls(prefs))
    }
}

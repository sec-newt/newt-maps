package io.github.secnewt.maps.saved

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.secnewt.maps.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class HomeShortcutTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val shortcuts get() = context.getSystemService(ShortcutManager::class.java).dynamicShortcuts

    @Test fun offeredOnlyWhileAHomeIsSet() {
        HomeShortcut.sync(context, hasHome = false)
        assertTrue(shortcuts.isEmpty())
        HomeShortcut.sync(context, hasHome = true)
        assertEquals(listOf("Drive home"), shortcuts.map { it.shortLabel.toString() })
        HomeShortcut.sync(context, hasHome = false)
        assertTrue(shortcuts.isEmpty())
    }


    @Test fun opensTheOpenMapAndAsksForTheRouteHome() {
        val intent = HomeShortcut.intent(context)
        assertEquals(HomeShortcut.ACTION, intent.action)
        assertEquals(MainActivity::class.java.name, intent.component?.className)
        // Back to the map that's already open, not a second copy of it.
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_SINGLE_TOP != 0)
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_CLEAR_TOP != 0)
    }
}

package io.github.secnewt.maps.saved

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import io.github.secnewt.maps.MainActivity
import io.github.secnewt.maps.R

/**
 * "Drive home" when the app icon is long-pressed: opens the map and finds the route home.
 * Offered only while a home is set, so it never leads to "no home set yet".
 */
object HomeShortcut {
    const val ID = "drive-home"
    const val ACTION = "io.github.secnewt.maps.DRIVE_HOME"

    /** The intent the shortcut opens. Comes back to the open map instead of starting it over. */
    fun intent(context: Context): Intent = Intent(ACTION).setClass(context, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    /** Offer the shortcut when [hasHome], take it away when not. */
    fun sync(context: Context, hasHome: Boolean) {
        val shortcuts = context.getSystemService(ShortcutManager::class.java) ?: return
        if (!hasHome) {
            shortcuts.removeDynamicShortcuts(listOf(ID))
            // A copy dragged onto the home screen can't be removed by the app, only greyed out.
            shortcuts.disableShortcuts(listOf(ID), "Set a home in Newt Maps first")
            return
        }
        shortcuts.enableShortcuts(listOf(ID))
        val info = ShortcutInfo.Builder(context, ID)
            .setShortLabel("Drive home")
            .setLongLabel("Drive home")
            .setIcon(Icon.createWithResource(context, R.drawable.ic_shortcut_home))
            .setIntent(intent(context))
            .build()
        shortcuts.dynamicShortcuts = listOf(info)
    }

    /** Lets the launcher learn it's used, so it keeps it near the top. */
    fun used(context: Context) {
        context.getSystemService(ShortcutManager::class.java)?.reportShortcutUsed(ID)
    }
}

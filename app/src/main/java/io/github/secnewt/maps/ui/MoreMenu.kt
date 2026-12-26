package io.github.secnewt.maps.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * The ⋮ button and its menu: the actions that don't earn a button of their own. Each item is
 * a big row in words. [description] is what screen readers say for the button, so two menus
 * on one screen don't read out the same.
 */
@Composable
internal fun MoreMenu(description: String, items: List<Pair<String, () -> Unit>>, size: Int = 56) {
    var open by remember { mutableStateOf(false) }
    Box {
        MapButton(Icons.Filled.MoreVert, description, { open = true }, size = size)
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            items.forEach { (label, action) ->
                DropdownMenuItem(
                    text = { Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) },
                    onClick = {
                        open = false
                        action()
                    },
                    modifier = Modifier.heightIn(min = 56.dp),
                )
            }
        }
    }
}

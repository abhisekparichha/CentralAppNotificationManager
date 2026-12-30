package io.github.abhisekparichha.canm

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.abhisekparichha.canm.core.model.QuietScheduleHelper

@Composable
fun DailyFocusScheduleDialog(
    initialStartMinutes: Int,
    initialEndMinutes: Int,
    initialEnabled: Boolean,
    onDismiss: () -> Unit,
    onSave: (startMinutes: Int, endMinutes: Int, enabled: Boolean) -> Unit
) {
    var startMinutes by remember { mutableIntStateOf(initialStartMinutes) }
    var endMinutes by remember { mutableIntStateOf(initialEndMinutes) }
    var enabled by remember { mutableStateOf(initialEnabled) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Daily focus schedule") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Repeat every day", style = MaterialTheme.typography.titleSmall)
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Start: ${QuietScheduleHelper.formatMinutes(startMinutes)}", style = MaterialTheme.typography.bodyMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = { startMinutes = (startMinutes - 30 + 1440) % 1440 }) { Text("−30m") }
                        OutlinedButton(onClick = { startMinutes = (startMinutes + 30) % 1440 }) { Text("+30m") }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("End: ${QuietScheduleHelper.formatMinutes(endMinutes)}", style = MaterialTheme.typography.bodyMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = { endMinutes = (endMinutes - 30 + 1440) % 1440 }) { Text("−30m") }
                        OutlinedButton(onClick = { endMinutes = (endMinutes + 30) % 1440 }) { Text("+30m") }
                    }
                }
                Text(
                    text = "Window: ${QuietScheduleHelper.formatWindow(startMinutes, endMinutes)}. Toggling Focus pause off pauses only today's window.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(startMinutes, endMinutes, enabled)
                onDismiss()
            }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

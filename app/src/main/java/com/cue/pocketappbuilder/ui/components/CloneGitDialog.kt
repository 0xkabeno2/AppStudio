package com.cue.pocketappbuilder.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp

@Composable
fun CloneGitDialog(onDismiss: () -> Unit, onClone: (url: String, branch: String) -> Unit) {
    var url by remember { mutableStateOf("https://github.com/") }
    var branch by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Clone from Git") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text("Repository URL") }, singleLine = true)
                OutlinedTextField(value = branch, onValueChange = { branch = it }, label = { Text("Branch (optional)") }, singleLine = true)
                Text("Private GitHub repos use the token saved under Sample apps.")
            }
        },
        confirmButton = { TextButton(onClick = { onClone(url, branch) }, enabled = url.length > 12) { Text("Clone") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

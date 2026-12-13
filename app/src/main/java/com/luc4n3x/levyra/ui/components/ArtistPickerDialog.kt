package com.luc4n3x.levyra.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.util.Locale

private val MULTI_ARTIST_SEPARATORS = Regex(
    """\s*(?:[,;/&+•،、]|\s+(?:feat\.?|ft\.?|featuring|with|vs\.?|x|×)\s+)\s*""",
    RegexOption.IGNORE_CASE
)

internal fun splitTrackArtists(rawArtist: String): List<String> {
    val trimmed = rawArtist.trim()
    if (trimmed.isBlank()) return emptyList()
    val seen = HashSet<String>()
    return MULTI_ARTIST_SEPARATORS.split(trimmed)
        .map { it.trim().trim('(', ')', '[', ']') }
        .filter { it.isNotBlank() && seen.add(it.lowercase(Locale.ROOT)) }
}

@Composable
internal fun ArtistPickerDialog(
    artists: List<String>,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    if (artists.isEmpty()) return
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Choose Artist",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                artists.forEach { artist ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onDismiss()
                                onSelect(artist)
                            }
                            .padding(vertical = 12.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Person,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = artist,
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

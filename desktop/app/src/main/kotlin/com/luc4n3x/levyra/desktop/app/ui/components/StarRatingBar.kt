package com.luc4n3x.levyra.desktop.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection

@Composable
internal fun InlineStarRatingBar(
    rating: Int,
    onRate: (Int) -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val activeColor = Color(0xFFFFC107)
    val inactiveColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.42f)
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        for (star in 1..5) {
            val filled = star <= rating
            Text(
                text = if (filled) "★" else "☆",
                fontSize = 14.sp,
                color = if (filled) activeColor else inactiveColor,
                modifier = Modifier
                    .clickable(enabled = enabled, role = Role.Button) {
                        onRate(if (rating == star) 0 else star)
                    }
                    .padding(horizontal = 2.dp, vertical = 2.dp)
            )
        }
    }
}

internal fun copyTextToClipboard(text: String) {
    runCatching {
        val clipboard = Toolkit.getDefaultToolkit().systemClipboard
        clipboard.setContents(StringSelection(text), null)
    }
}

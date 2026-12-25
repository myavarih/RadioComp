package com.luc4n3x.levyra.desktop.app.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import com.luc4n3x.levyra.desktop.app.ui.components.Artwork
import com.luc4n3x.levyra.desktop.app.ui.components.rememberArtworkRequest
import com.luc4n3x.levyra.desktop.app.ui.icons.LevyraIcons
import com.luc4n3x.levyra.desktop.app.ui.icons.OfflineIcons
import com.luc4n3x.levyra.desktop.app.ui.theme.LevyraBrand
import com.luc4n3x.levyra.feature.discovery.DiscoveryCard
import com.luc4n3x.levyra.ui.i18n.DiscoveryCopy
import com.luc4n3x.levyra.ui.i18n.SmartMusicCopy
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.min

@Composable
internal fun homePageGlow(): Modifier {
    if (MaterialTheme.colorScheme.surfaceContainerLowest.luminance() > 0.5f) return Modifier
    return Modifier.drawBehind { drawRect(HomeCanvasDark) }
}

private val HomeCanvasDark = Color(0xFF131619)

@Composable
internal fun GenreTopTile(title: String, kicker: String, artists: String, artworkUrl: String, onClick: () -> Unit) {
    val request = rememberArtworkRequest(artworkUrl)
    val caption = remember(kicker, artists) { listOf(kicker, artists).filter(String::isNotBlank).joinToString(" · ") }
    Column(Modifier.width(GenreTileSize).clickable(role = Role.Button, onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
            if (request != null) {
                AsyncImage(model = request, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
        }
        Text(
            title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 10.dp)
        )
        Text(caption, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private val GenreTileSize = 200.dp

@Composable
internal fun DiscoveryStack(
    cards: List<DiscoveryCard>,
    action: Pair<Color, Color>,
    copy: DiscoveryCopy,
    music: SmartMusicCopy,
    compact: Boolean,
    lift: () -> Float,
    onOpen: () -> Unit
) {
    val front = cards.firstOrNull() ?: return
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val cardWidth = if (compact) StackCompactWidth else StackWidth
    val density = LocalDensity.current
    val widthPx = with(density) { cardWidth.toPx() }
    val peekPx = with(density) { StackPeek.toPx() }
    val progress = (abs(offset.value) / (widthPx * StackOpenFraction)).coerceIn(0f, 1f)
    val dragState = rememberDraggableState { delta -> scope.launch { offset.snapTo(offset.value + delta) } }
    Box(Modifier.fillMaxWidth().height(cardWidth / StackRatio + StackPeek * 2), contentAlignment = Alignment.BottomCenter) {
        for (depth in 2 downTo 1) {
            val card = cards.getOrNull(depth) ?: continue
            val step = (depth - progress).coerceAtLeast(0f)
            Artwork(
                discoveryArtworkUrl(card),
                Modifier.zIndex(-depth.toFloat()).width(cardWidth).aspectRatio(StackRatio).graphicsLayer {
                    val fan = lift() * depth
                    scaleX = 1f - 0.06f * step
                    scaleY = 1f - 0.06f * step
                    translationY = -peekPx * step - fan * 6f
                    rotationZ = if (depth == 1) -2f * fan else 2f * fan
                    alpha = 1f - 0.18f * step
                },
                cornerRadius = StackCorner
            )
        }
        Box(
            Modifier.zIndex(1f).width(cardWidth).aspectRatio(StackRatio)
                .graphicsLayer {
                    translationX = offset.value
                    rotationZ = offset.value / widthPx * StackTilt
                    translationY = -lift() * 4f
                }
                .clip(RoundedCornerShape(StackCorner))
                .draggable(
                    state = dragState,
                    orientation = Orientation.Horizontal,
                    onDragStopped = {
                        if (abs(offset.value) > widthPx * StackOpenFraction) onOpen()
                        offset.animateTo(0f, spring(dampingRatio = 0.72f, stiffness = 420f))
                    }
                )
                .clickable(onClickLabel = copy.start, role = Role.Button, onClick = onOpen)
        ) {
            Artwork(discoveryArtworkUrl(front), Modifier.fillMaxSize(), cornerRadius = 0.dp)
            Box(Modifier.fillMaxSize().background(StackScrim))
            Row(
                Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(18.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(LevyraIcons.Sparkle, contentDescription = null, tint = Color.White.copy(alpha = 0.86f), modifier = Modifier.size(13.dp))
                        Text(
                            discoveryReasonLabel(front, copy, music),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.86f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(front.track.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(front.track.artist, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.78f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Box(Modifier.size(48.dp).clip(CircleShape).background(action.first), contentAlignment = Alignment.Center) {
                    Icon(LevyraIcons.Play, contentDescription = null, tint = action.second, modifier = Modifier.size(24.dp))
                }
            }
        }
    }
}

private val StackWidth = 400.dp
private val StackCompactWidth = 230.dp
private val StackCorner = 28.dp
private val StackPeek = 10.dp
private const val StackRatio = 1.22f
private const val StackOpenFraction = 0.32f
private const val StackTilt = 8f
private val StackScrim = Brush.verticalGradient(0f to Color.Transparent, 0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.78f))

@Composable
internal fun HomeLocalModeChip(
    enabled: Boolean,
    label: String,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val container = if (enabled) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        Color.Black.copy(alpha = 0.28f)
    }
    val content = if (enabled) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        Color.White
    }
    val borderColor = if (enabled) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
    } else {
        Color.White.copy(alpha = 0.16f)
    }
    Row(
        modifier
            .clip(CircleShape)
            .background(container)
            .border(1.dp, borderColor, CircleShape)
            .clickable(role = Role.Switch, onClick = onToggle)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = OfflineIcons.Folder,
            contentDescription = null,
            tint = if (enabled) content else LevyraBrand.soft,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = if (enabled) FontWeight.SemiBold else FontWeight.Medium,
            color = content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun LocalModeHomeBanner(
    title: String,
    message: String,
    turnOffLabel: String,
    onTurnOff: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(22.dp)
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), shape)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(
            Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = OfflineIcons.Folder,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(20.dp)
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        OutlinedButton(onClick = onTurnOff) {
            Text(turnOffLabel)
        }
    }
}

@Composable
internal fun LocalModeEmptyStateCard(
    title: String,
    subtitle: String,
    addFolderLabel: String,
    turnOffLabel: String,
    onAddFolder: () -> Unit,
    onTurnOff: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f), shape)
            .padding(horizontal = 28.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = OfflineIcons.Folder,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(26.dp)
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier.padding(top = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(onClick = onAddFolder) {
                Text(addFolderLabel)
            }
            OutlinedButton(onClick = onTurnOff) {
                Text(turnOffLabel)
            }
        }
    }
}

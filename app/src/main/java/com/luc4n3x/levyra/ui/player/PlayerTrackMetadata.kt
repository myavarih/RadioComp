package com.luc4n3x.levyra.ui.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.DropdownMenu
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

import com.luc4n3x.levyra.ui.components.LevyraMarqueeSpec
import com.luc4n3x.levyra.ui.components.LevyraMediaTitle

import com.luc4n3x.levyra.ui.theme.*
import com.luc4n3x.levyra.ui.theme.LevyraIsNocturne

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.outlined.ThumbUp as OutlinedThumbUp
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.draw.clip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.luc4n3x.levyra.domain.Track
import com.luc4n3x.levyra.ui.components.PlayerGlassIconButton
import com.luc4n3x.levyra.ui.components.levyraMarquee
import com.luc4n3x.levyra.ui.components.rememberLevyraFavoriteMorphShape
import com.luc4n3x.levyra.ui.theme.LevyraHapticAction
import com.luc4n3x.levyra.ui.theme.LevyraMotion
import com.luc4n3x.levyra.ui.theme.LevyraPlayerDesign
import com.luc4n3x.levyra.ui.theme.LevyraTypeRhythm
import com.luc4n3x.levyra.ui.theme.LocalLevyraHaptics

private const val FavoritePopScale = 1.14f

@Composable
internal fun PlayerTrackMetadata(
    track: Track,
    isFavorite: Boolean,
    surfaces: PlayerSurfaceTokens,
    animationsEnabled: Boolean,
    stepDirection: Int,
    compact: Boolean,
    openArtistLabel: String,
    favoritesLabel: String,
    onArtistClick: (Int) -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier,
    moreLabel: String = "",
    onMore: (() -> Unit)? = null
) {
    val appleMusic = PlayerAppleMusicStyle
    val prism = PlayerPrismStyle
    val titleSize = metadataTitleSize(compact, appleMusic, prism)
    val artistSize = metadataArtistSize(compact, appleMusic)
    val ratingCtx = LocalPlayerRatingContext.current

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (com.luc4n3x.levyra.ui.theme.LevyraIsAtelier && !ratingCtx.fiveStarMode) {
                Spacer(modifier = Modifier.width(LevyraPlayerDesign.MinimumTouchTarget + LevyraPlayerDesign.SpaceMd))
            }
            AnimatedContent(
                targetState = track,
                modifier = Modifier.weight(1f),
                transitionSpec = { LevyraMotion.trackChange(animationsEnabled, stepDirection) },
                contentKey = { it.id },
                label = "player-metadata"
            ) { shown ->
                val isCurrent = shown.id == track.id
                val atelier = com.luc4n3x.levyra.ui.theme.LevyraIsAtelier
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = if (atelier) Alignment.CenterHorizontally else Alignment.Start
                ) {
                    LevyraMediaTitle(
                        text = shown.title,
                        explicit = shown.explicit,
                        color = if (LevyraIsQobuz) QobuzDesign.playerContent else surfaces.content,
                        fontSize = titleSize,
                        lineHeight = LevyraTypeRhythm.lineHeight(titleSize),
                        fontWeight = metadataTitleWeight(appleMusic, prism),
                        letterSpacing = metadataTitleLetterSpacing(appleMusic),
                        maxLines = if (animationsEnabled) 1 else 2,
                        overflow = TextOverflow.Ellipsis,
                        marqueeEnabled = animationsEnabled,
                        iterations = LevyraMarqueeSpec.PlayerIterations,
                        initialDelayMillis = LevyraMarqueeSpec.PlayerInitialDelayMillis,
                        velocity = LevyraMarqueeSpec.PlayerVelocity,
                        modifier = if (atelier) Modifier.align(Alignment.CenterHorizontally) else Modifier
                    )
                    PlayerArtistText(
                        track = shown,
                        color = if (LevyraIsQobuz) QobuzDesign.playerContentSecondary else surfaces.contentMuted,
                        style = TextStyle(
                            fontFamily = MaterialTheme.typography.titleMedium.fontFamily,
                            fontSize = artistSize,
                            lineHeight = LevyraTypeRhythm.lineHeight(artistSize),
                            fontWeight = metadataArtistWeight(appleMusic),
                            letterSpacing = (-0.1).sp,
                            textAlign = if (atelier) androidx.compose.ui.text.style.TextAlign.Center else androidx.compose.ui.text.style.TextAlign.Start
                        ),
                        onClickLabel = openArtistLabel,
                        onArtistClick = onArtistClick,
                        enabled = isCurrent
                    )
                }
            }
            if (!ratingCtx.fiveStarMode) {
                Spacer(modifier = Modifier.width(LevyraPlayerDesign.SpaceMd))
                PlayerFavoriteButton(
                    trackId = track.id,
                    isFavorite = isFavorite,
                    surfaces = surfaces,
                    label = favoritesLabel,
                    animated = animationsEnabled,
                    onToggle = onToggleFavorite
                )
            }
            if (onMore != null) AppleMusicPlayerMoreButton(moreLabel, onMore)
        }
        if (ratingCtx.fiveStarMode) {
            Spacer(modifier = Modifier.height(8.dp))
            SkinNativeInlineFiveStarBar(
                rating = ratingCtx.currentRating,
                surfaces = surfaces,
                onRate = ratingCtx.onRate
            )
        }
    }
}

@Composable
private fun AppleMusicPlayerMoreButton(label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(LevyraPlayerDesign.MinimumTouchTarget)) {
        Box(
            Modifier.size(30.dp).clip(androidx.compose.foundation.shape.CircleShape).background(AppleMusicVibrant.quaternary),
            contentAlignment = Alignment.Center
        ) {
            Icon(PlayerIcons.more, label, tint = AppleMusicVibrant.primary, modifier = Modifier.size(19.dp))
        }
    }
}

private fun metadataTitleSize(compact: Boolean, appleMusic: Boolean, prism: Boolean): TextUnit = when {
    LevyraIsQobuz -> 18.sp
    com.luc4n3x.levyra.ui.theme.LevyraIsMono -> 24.sp
    com.luc4n3x.levyra.ui.theme.LevyraIsAtelier -> 20.sp
    LevyraIsYouTubeMusic -> 24.sp
    LevyraIsSpotify -> 22.sp
    appleMusic -> 20.sp
    prism -> 23.sp
    LevyraIsNocturne -> if (compact) 22.sp else 25.sp
    compact -> 23.sp
    else -> 27.sp
}

private fun metadataArtistSize(compact: Boolean, appleMusic: Boolean): TextUnit = when {
    LevyraIsQobuz -> 16.sp
    com.luc4n3x.levyra.ui.theme.LevyraIsMono -> 15.sp
    com.luc4n3x.levyra.ui.theme.LevyraIsAtelier -> 13.sp
    LevyraIsYouTubeMusic -> 16.sp
    LevyraIsSpotify -> 16.sp
    appleMusic -> 20.sp
    compact -> 15.sp
    else -> 16.5.sp
}

private fun metadataTitleWeight(appleMusic: Boolean, prism: Boolean): FontWeight = when {
    LevyraIsQobuz -> FontWeight.Bold
    com.luc4n3x.levyra.ui.theme.LevyraIsMono -> FontWeight.Bold
    com.luc4n3x.levyra.ui.theme.LevyraIsAtelier -> FontWeight.Medium
    LevyraIsYouTubeMusic -> FontWeight.Bold
    LevyraIsSpotify -> FontWeight.Bold
    appleMusic -> FontWeight.Medium
    LevyraIsNocturne || prism -> FontWeight.Medium
    else -> FontWeight.ExtraBold
}

private fun metadataTitleLetterSpacing(appleMusic: Boolean): TextUnit =
    if (LevyraIsQobuz) 0.sp else if (LevyraIsSpotify) (-0.4).sp else if (LevyraIsYouTubeMusic) (-0.2).sp else if (appleMusic) (-0.3).sp else (-0.8).sp

private fun metadataArtistWeight(appleMusic: Boolean): FontWeight =
    if (LevyraIsSpotify || appleMusic || LevyraIsYouTubeMusic || LevyraIsQobuz) FontWeight.Normal else FontWeight.Medium

internal data class PlayerRatingContext(
    val fiveStarMode: Boolean = false,
    val currentRating: Int = 0,
    val onRate: (Int) -> Unit = {}
)

internal val LocalPlayerRatingContext = staticCompositionLocalOf { PlayerRatingContext() }

@Composable
internal fun PlayerFavoriteButton(
    trackId: String,
    isFavorite: Boolean,
    surfaces: PlayerSurfaceTokens,
    label: String,
    animated: Boolean,
    onToggle: () -> Unit
) {
    val haptics = LocalLevyraHaptics.current
    val pop = rememberFavoritePop(trackId, isFavorite, animated)
    val handleToggle = {
        haptics.perform(LevyraHapticAction.Favorite)
        onToggle()
    }
    when {
        LevyraIsSpotify -> SpotifyPlayerFavoriteButton(isFavorite, label, pop.value, handleToggle)
        LevyraIsYouTubeMusic -> YouTubeMusicPlayerFavoriteButton(isFavorite, label, pop.value, handleToggle)
        LevyraIsQobuz -> QobuzPlayerFavoriteButton(isFavorite, label, handleToggle)
        com.luc4n3x.levyra.ui.theme.LevyraIsMono -> MonoPlayerFavoriteButton(isFavorite, label, pop.value, handleToggle)
        PlayerAppleMusicStyle -> AppleMusicPlayerFavoriteButton(isFavorite, label, pop.value, handleToggle)
        else -> DefaultPlayerFavoriteButton(isFavorite, surfaces, label, animated, pop.value, handleToggle)
    }
}

/**
 * Inline, zero-popup 5-star rating bar styled natively to match each Levyra player skin.
 */
@Composable
internal fun SkinNativeInlineFiveStarBar(
    rating: Int,
    surfaces: PlayerSurfaceTokens,
    onRate: (Int) -> Unit,
    modifier: Modifier = Modifier,
    forceCentered: Boolean = false
) {
    val haptics = LocalLevyraHaptics.current
    val rated = rating > 0
    val gold = Color(0xFFFFC107)
    val centered = forceCentered || com.luc4n3x.levyra.ui.theme.LevyraIsAtelier

    val activeTint = when {
        LevyraIsSpotify -> SpotifyDesign.green
        PlayerAppleMusicStyle -> AppleMusicVibrant.primary
        LevyraIsYouTubeMusic -> Color.White
        else -> gold
    }
    val inactiveTint = when {
        LevyraIsSpotify -> SpotifyDesign.text.copy(alpha = 0.30f)
        PlayerAppleMusicStyle -> AppleMusicVibrant.primary.copy(alpha = 0.30f)
        LevyraIsYouTubeMusic -> Color.White.copy(alpha = 0.32f)
        LevyraIsQobuz -> QobuzDesign.playerContentSecondary.copy(alpha = 0.38f)
        else -> surfaces.content.copy(alpha = 0.32f)
    }
    val containerColor = when {
        LevyraIsSpotify -> Color.Transparent
        LevyraIsYouTubeMusic -> Color.Transparent
        LevyraIsQobuz || com.luc4n3x.levyra.ui.theme.LevyraIsMono -> Color.Transparent
        com.luc4n3x.levyra.ui.theme.LevyraIsAtelier -> Color.Transparent
        PlayerAppleMusicStyle -> AppleMusicVibrant.quaternary
        else -> surfaces.fillFor(rated).copy(alpha = 0.65f)
    }
    val showCapsule = containerColor != Color.Transparent
    val starSize = when {
        com.luc4n3x.levyra.ui.theme.LevyraIsAtelier -> 18.dp
        PlayerAppleMusicStyle -> 19.dp
        LevyraIsSpotify || LevyraIsYouTubeMusic -> 22.dp
        else -> 21.dp
    }

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = if (centered) Alignment.Center else Alignment.CenterStart
    ) {
        Row(
            modifier = Modifier
                .then(
                    if (showCapsule) {
                        Modifier
                            .clip(androidx.compose.foundation.shape.CircleShape)
                            .background(containerColor)
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                    } else {
                        Modifier.padding(vertical = 2.dp)
                    }
                ),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            for (star in 1..5) {
                Icon(
                    imageVector = if (star <= rating) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                    contentDescription = "Rate $star stars",
                    tint = if (star <= rating) activeTint else inactiveTint,
                    modifier = Modifier
                        .size(starSize)
                        .clickable {
                            haptics.perform(LevyraHapticAction.Favorite)
                            val next = if (star == rating) 0 else star
                            onRate(next)
                        }
                )
            }
            if (rated) {
                Spacer(Modifier.width(4.dp))
                Text(
                    text = if (LevyraIsQobuz || com.luc4n3x.levyra.ui.theme.LevyraIsMono) "$rating.0 / 5" else "$rating / 5",
                    color = activeTint.copy(alpha = 0.9f),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun SpotifyPlayerFavoriteButton(
    isFavorite: Boolean,
    label: String,
    scale: Float,
    onToggle: () -> Unit
) {
    IconButton(
        onClick = onToggle,
        modifier = Modifier.size(LevyraPlayerDesign.MinimumTouchTarget)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .semantics { toggleableState = ToggleableState(isFavorite) }
    ) {
        Icon(
            if (isFavorite) Icons.Rounded.CheckCircle else Icons.Rounded.AddCircleOutline, label,
            tint = if (isFavorite) SpotifyDesign.green else SpotifyDesign.text, modifier = Modifier.size(28.dp)
        )
    }
}

@Composable
private fun YouTubeMusicPlayerFavoriteButton(
    isFavorite: Boolean,
    label: String,
    scale: Float,
    onToggle: () -> Unit
) {
    IconButton(
        onClick = onToggle,
        modifier = Modifier.size(LevyraPlayerDesign.MinimumTouchTarget)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .semantics { toggleableState = ToggleableState(isFavorite) }
    ) {
        Icon(if (isFavorite) Icons.Rounded.ThumbUp else Icons.Outlined.OutlinedThumbUp, label, tint = Color.White, modifier = Modifier.size(24.dp))
    }
}

@Composable
private fun AppleMusicPlayerFavoriteButton(
    isFavorite: Boolean,
    label: String,
    scale: Float,
    onToggle: () -> Unit
) {
    IconButton(
        onClick = onToggle,
        modifier = Modifier.size(LevyraPlayerDesign.MinimumTouchTarget)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .semantics { toggleableState = ToggleableState(isFavorite) }
    ) {
        Box(
            Modifier.size(30.dp).clip(androidx.compose.foundation.shape.CircleShape)
                .background(if (isFavorite) AppleMusicVibrant.primary else AppleMusicVibrant.quaternary),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                PlayerIcons.favorite(isFavorite), label,
                tint = if (isFavorite) Color.Black.copy(alpha = 0.78f) else AppleMusicVibrant.primary, modifier = Modifier.size(19.dp)
            )
        }
    }
}

@Composable
private fun DefaultPlayerFavoriteButton(
    isFavorite: Boolean,
    surfaces: PlayerSurfaceTokens,
    label: String,
    animated: Boolean,
    scale: Float,
    onToggle: () -> Unit
) {
    val tint by animateColorAsState(
        targetValue = surfaces.tintFor(isFavorite, surfaces.content),
        animationSpec = LevyraPlayerDesign.motion(animated, LevyraPlayerDesign.standardTween(200)),
        label = "player-favorite-tint"
    )
    val fill by animateColorAsState(
        targetValue = surfaces.fillFor(isFavorite),
        animationSpec = LevyraPlayerDesign.motion(animated, LevyraPlayerDesign.standardTween(200)),
        label = "player-favorite-fill"
    )
    val outline = surfaces.segmentOutline
    PlayerGlassIconButton(
        icon = PlayerIcons.favorite(isFavorite),
        contentDescription = label,
        size = 44.dp,
        iconSize = 23.dp,
        tint = tint,
        fill = fill,
        borderTop = outline,
        borderBottom = outline,
        shape = if (PlayerPrismStyle) androidx.compose.foundation.shape.CircleShape else rememberLevyraFavoriteMorphShape(favorite = isFavorite, animated = animated),
        modifier = Modifier
            .size(LevyraPlayerDesign.MinimumTouchTarget)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .semantics { toggleableState = ToggleableState(isFavorite) },
        onClick = onToggle
    )
}

internal fun shouldTriggerFavoritePop(
    previousTrackId: String?,
    currentTrackId: String,
    wasFavorite: Boolean,
    isFavorite: Boolean,
    animated: Boolean
): Boolean =
    animated && previousTrackId == currentTrackId && !wasFavorite && isFavorite

@Composable
internal fun rememberFavoritePop(
    trackId: String,
    isFavorite: Boolean,
    animated: Boolean
): Animatable<Float, *> {
    val pop = remember(trackId) { Animatable(1f) }
    var wasFavorite by remember(trackId) { mutableStateOf(isFavorite) }

    LaunchedEffect(trackId, isFavorite, animated) {
        val shouldPop = shouldTriggerFavoritePop(
            previousTrackId = trackId,
            currentTrackId = trackId,
            wasFavorite = wasFavorite,
            isFavorite = isFavorite,
            animated = animated
        )
        wasFavorite = isFavorite

        if (!shouldPop) {
            pop.snapTo(1f)
            return@LaunchedEffect
        }
        pop.animateTo(FavoritePopScale, tween(LevyraMotion.Durations.Instant, easing = LevyraMotion.Easings.Decelerate))
        pop.animateTo(1f, LevyraMotion.feedback.spec())
    }
    return pop
}

package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.battle.BattleSnapshot
import com.example.battle.VisualAudioMode

/**
 * Full-bleed zero-UI battlefield container routing each frame to the dedicated
 * rendering engine (8-Bit Retro, 16-Bit Retro, or OLED) with four invisible corner
 * touch targets and a launch-only control guide overlay that fades out on tap.
 */
@Composable
fun BattlefieldScreen(
    snapshot: BattleSnapshot,
    showControlGuide: Boolean,
    audioMuted: Boolean,
    hapticsEnabled: Boolean,
    onDismissControlGuide: () -> Unit,
    onViewportChanged: (Float, Float) -> Unit,
    onCycleMode: () -> Unit,
    onToggleWeather: () -> Unit,
    onToggleAudioMute: () -> Unit,
    onToggleHaptics: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { sz ->
                onViewportChanged(sz.width.toFloat(), sz.height.toFloat())
            }
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .testTag("battlefield_canvas")
        ) {
            when (snapshot.visualAudioMode) {
                VisualAudioMode.EIGHT_BIT_RETRO -> with(EightBitRenderer) { render(snapshot) }
                VisualAudioMode.SIXTEEN_BIT_RETRO -> with(SixteenBitRenderer) { render(snapshot) }
                VisualAudioMode.OLED -> with(OledRenderer) { render(snapshot) }
            }
        }

        // Four invisible 72.dp corner gesture zones (zero HUD during ambient playback)
        InvisibleCornerZone(
            alignment = Alignment.TopEnd,
            tag = "mode_toggle_zone",
            description = stringResource(R.string.cd_toggle_atmosphere),
            onClick = onCycleMode
        )
        InvisibleCornerZone(
            alignment = Alignment.TopStart,
            tag = "weather_toggle_zone",
            description = stringResource(R.string.cd_toggle_weather),
            onClick = onToggleWeather
        )
        InvisibleCornerZone(
            alignment = Alignment.BottomStart,
            tag = "audio_mute_zone",
            description = stringResource(R.string.cd_toggle_audio),
            onClick = onToggleAudioMute
        )
        InvisibleCornerZone(
            alignment = Alignment.BottomEnd,
            tag = "haptics_toggle_zone",
            description = stringResource(R.string.cd_toggle_haptics),
            onClick = onToggleHaptics
        )

        // Launch control guide overlay — tap anywhere to fade away into pure ambient mode
        AnimatedVisibility(
            visible = showControlGuide,
            exit = fadeOut(animationSpec = tween(durationMillis = 550)),
            modifier = Modifier.fillMaxSize()
        ) {
            ControlGuideOverlay(
                audioMuted = audioMuted,
                hapticsEnabled = hapticsEnabled,
                onDismiss = onDismissControlGuide
            )
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.InvisibleCornerZone(
    alignment: Alignment,
    tag: String,
    description: String,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .align(alignment)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .size(72.dp)
            .testTag(tag)
            .semantics {
                contentDescription = description
                role = Role.Button
            }
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            )
    )
}

@Composable
private fun ControlGuideOverlay(
    audioMuted: Boolean,
    hapticsEnabled: Boolean,
    onDismiss: () -> Unit
) {
    val dismissDescription = stringResource(R.string.cd_dismiss_guide)
    val dismissInteraction = remember { MutableInteractionSource() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x9E050B14))
            .testTag("control_guide_overlay")
            .semantics {
                contentDescription = dismissDescription
                role = Role.Button
            }
            .clickable(
                interactionSource = dismissInteraction,
                indication = null,
                onClick = onDismiss
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(14.dp)
    ) {
        CornerCalloutBadge(
            text = stringResource(R.string.guide_corner_top_left),
            borderColor = Color(0xFF68B8FF),
            textColor = Color(0xFFA8DCFF),
            modifier = Modifier.align(Alignment.TopStart)
        )
        CornerCalloutBadge(
            text = stringResource(R.string.guide_corner_top_right),
            borderColor = Color(0xFFFFB448),
            textColor = Color(0xFFFFD478),
            modifier = Modifier.align(Alignment.TopEnd)
        )
        CornerCalloutBadge(
            text = stringResource(if (audioMuted) R.string.guide_corner_bottom_left_muted else R.string.guide_corner_bottom_left_on),
            borderColor = if (audioMuted) Color(0xFF9E6666) else Color(0xFF6CE0B8),
            textColor = if (audioMuted) Color(0xFFE4A8A8) else Color(0xFFA8F6DC),
            modifier = Modifier.align(Alignment.BottomStart)
        )
        CornerCalloutBadge(
            text = stringResource(if (hapticsEnabled) R.string.guide_corner_bottom_right_on else R.string.guide_corner_bottom_right_off),
            borderColor = if (hapticsEnabled) Color(0xFF6CE0B8) else Color(0xFF9E6666),
            textColor = if (hapticsEnabled) Color(0xFFA8F6DC) else Color(0xFFE4A8A8),
            modifier = Modifier.align(Alignment.BottomEnd)
        )

        // Centered naval theater briefing card
        Surface(
            color = Color(0xD80A1320),
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, Color(0xFF4A6E94)),
            modifier = Modifier
                .align(Alignment.Center)
                .widthIn(max = 390.dp)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(7.dp),
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 16.dp)
            ) {
                Text(
                    text = stringResource(R.string.guide_title),
                    color = Color(0xFFEAF3FC),
                    fontSize = 19.sp,
                    letterSpacing = 4.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
                Text(
                    text = stringResource(R.string.guide_subtitle),
                    color = Color(0xFF7FA8D0),
                    fontSize = 10.sp,
                    letterSpacing = 2.sp,
                    fontWeight = FontWeight.Medium,
                    fontFamily = FontFamily.Monospace
                )
                HorizontalDivider(
                    color = Color(0xFF28415C),
                    modifier = Modifier.padding(vertical = 3.dp)
                )
                GuideRow(
                    title = stringResource(R.string.guide_row_corners_title),
                    description = stringResource(R.string.guide_row_corners_desc)
                )
                GuideRow(
                    title = stringResource(R.string.guide_row_ambient_title),
                    description = stringResource(R.string.guide_row_ambient_desc)
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.guide_dismiss_hint),
                    color = Color(0xFFFFC864),
                    fontSize = 11.sp,
                    letterSpacing = 1.5.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
    }
}

@Composable
private fun CornerCalloutBadge(
    text: String,
    borderColor: Color,
    textColor: Color,
    modifier: Modifier = Modifier
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .border(
                width = 1.5.dp,
                color = borderColor,
                shape = RoundedCornerShape(6.dp)
            )
            .background(Color(0xCC0C1726), RoundedCornerShape(6.dp))
            .padding(horizontal = 9.dp, vertical = 7.dp)
    ) {
        Text(
            text = text,
            color = textColor,
            fontSize = 10.sp,
            lineHeight = 13.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun GuideRow(
    title: String,
    description: String
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(vertical = 2.dp)
    ) {
        Text(
            text = title.uppercase(),
            color = Color(0xFFD8E9F8),
            fontSize = 11.sp,
            letterSpacing = 1.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
        Text(
            text = description,
            color = Color(0xFF9EB6CE),
            fontSize = 11.sp,
            lineHeight = 15.sp,
            textAlign = TextAlign.Center
        )
    }
}

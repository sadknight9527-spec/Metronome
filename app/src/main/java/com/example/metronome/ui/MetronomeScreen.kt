package com.example.metronome.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.metronome.MAX_BPM
import com.example.metronome.MIN_BPM
import com.example.metronome.MetronomeController
import com.example.metronome.TIME_SIGNATURES
import com.example.metronome.pulseTransitionMs
import com.example.metronome.ui.theme.Accent
import com.example.metronome.ui.theme.AccentDarkBg
import com.example.metronome.ui.theme.BgDark
import com.example.metronome.ui.theme.BorderColor
import com.example.metronome.ui.theme.DotInactive
import com.example.metronome.ui.theme.OnAccent
import com.example.metronome.ui.theme.PanelBg
import com.example.metronome.ui.theme.TextPrimary
import com.example.metronome.ui.theme.TextSecondary
import kotlin.math.roundToInt

@Composable
fun MetronomeScreen(
    controller: MetronomeController,
    modifier: Modifier = Modifier,
) {
    val transitionMs = pulseTransitionMs(controller.bpm).toInt()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(BgDark),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding(),
        ) {
            // 顶部仅右上角拍号按钮
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                TimeSignatureButton(
                    label = controller.timeSignature,
                    active = controller.sheetOpen,
                    onClick = controller::openSheet,
                )
            }

            // 中间区域：节拍圆点 + BPM 圆盘（垂直居中偏上）
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(bottom = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                BeatDotsRow(
                    beatsPerBar = controller.beatsPerBar,
                    currentBeat = controller.currentBeat,
                    transitionMs = transitionMs,
                )
                Spacer(modifier = Modifier.height(28.dp))
                BpmDisc(
                    bpm = controller.bpm,
                    pulsing = controller.pulse,
                    transitionMs = transitionMs,
                )
            }

            // 调速行
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircleStepButton(
                    symbol = "−",
                    onClick = controller::decreaseBpm,
                )
                Slider(
                    value = controller.bpm.toFloat(),
                    onValueChange = { controller.updateBpm(it.roundToInt()) },
                    valueRange = MIN_BPM.toFloat()..MAX_BPM.toFloat(),
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp),
                    colors = SliderDefaults.colors(
                        thumbColor = Accent,
                        activeTrackColor = Accent,
                        inactiveTrackColor = DotInactive,
                        activeTickColor = Color.Transparent,
                        inactiveTickColor = Color.Transparent,
                    ),
                )
                CircleStepButton(
                    symbol = "+",
                    onClick = controller::increaseBpm,
                )
            }

            Spacer(modifier = Modifier.height(32.dp))

            // 底部操作行：TAP + 播放/暂停
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TapButton(
                    highlighted = controller.tapHighlighted,
                    onClick = controller::tap,
                )
                Spacer(modifier = Modifier.width(24.dp))
                PlayPauseButton(
                    playing = controller.playing,
                    onClick = controller::togglePlay,
                )
            }

            Spacer(modifier = Modifier.height(36.dp))
        }

        // 拍号选择底部面板：遮罩 + 面板
        AnimatedVisibility(
            visible = controller.sheetOpen,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(150)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = controller::closeSheet,
                    ),
            )
        }

        AnimatedVisibility(
            visible = controller.sheetOpen,
            enter = slideInVertically(
                initialOffsetY = { it },
                animationSpec = tween(220),
            ),
            exit = slideOutVertically(
                targetOffsetY = { it },
                animationSpec = tween(180),
            ),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            TimeSignatureSheet(
                current = controller.timeSignature,
                onSelect = controller::selectTimeSignature,
            )
        }
    }
}

@Composable
private fun TimeSignatureButton(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier = Modifier
            .height(32.dp)
            .clip(shape)
            .background(PanelBg)
            .border(1.dp, if (active) Accent else BorderColor, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (active) Accent else TextPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun BeatDotsRow(
    beatsPerBar: Int,
    currentBeat: Int,
    transitionMs: Int,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (i in 0 until beatsPerBar) {
            val isAccent = i == 0
            val active = i == currentBeat
            val baseSize = if (isAccent) 20.dp else 16.dp
            val scale by animateFloatAsState(
                targetValue = if (active) 1.15f else 1f,
                animationSpec = tween(durationMillis = transitionMs),
                label = "dotScale",
            )
            val color by animateColorAsState(
                targetValue = when {
                    active && isAccent -> Accent
                    active -> TextPrimary
                    else -> DotInactive
                },
                animationSpec = tween(durationMillis = transitionMs),
                label = "dotColor",
            )
            Box(
                modifier = Modifier
                    .size(baseSize)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
                    .clip(CircleShape)
                    .background(color),
            )
        }
    }
}

@Composable
private fun BpmDisc(
    bpm: Int,
    pulsing: Boolean,
    transitionMs: Int,
) {
    val backgroundColor by animateColorAsState(
        targetValue = if (pulsing) AccentDarkBg else PanelBg,
        animationSpec = tween(durationMillis = transitionMs),
        label = "discBackground",
    )
    val borderColor by animateColorAsState(
        targetValue = if (pulsing) Accent else BorderColor,
        animationSpec = tween(durationMillis = transitionMs),
        label = "discBorder",
    )
    val scale by animateFloatAsState(
        targetValue = if (pulsing) 1.04f else 1f,
        animationSpec = tween(durationMillis = transitionMs),
        label = "discScale",
    )

    Box(
        modifier = Modifier
            .size(200.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(backgroundColor)
            .border(2.dp, borderColor, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = bpm.toString(),
                style = TextStyle(
                    color = TextPrimary,
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum",
                ),
            )
            Text(
                text = "BPM",
                color = TextSecondary,
                fontSize = 12.sp,
                letterSpacing = 3.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun CircleStepButton(
    symbol: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(PanelBg)
            .border(1.dp, BorderColor, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = symbol,
            color = TextPrimary,
            fontSize = 20.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun TapButton(
    highlighted: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(50)
    val backgroundColor by animateColorAsState(
        targetValue = if (highlighted) AccentDarkBg else PanelBg,
        animationSpec = tween(durationMillis = 80),
        label = "tapBackground",
    )
    val borderColor by animateColorAsState(
        targetValue = if (highlighted) Accent else BorderColor,
        animationSpec = tween(durationMillis = 80),
        label = "tapBorder",
    )
    val textColor by animateColorAsState(
        targetValue = if (highlighted) Accent else TextPrimary,
        animationSpec = tween(durationMillis = 80),
        label = "tapText",
    )

    Box(
        modifier = Modifier
            .height(44.dp)
            .width(104.dp)
            .clip(shape)
            .background(backgroundColor)
            .border(1.dp, borderColor, shape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "TAP",
            color = textColor,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 2.sp,
        )
    }
}

@Composable
private fun PlayPauseButton(
    playing: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(64.dp)
            .clip(CircleShape)
            .background(Accent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(24.dp)) {
            if (playing) {
                val barWidth = size.width * 0.24f
                val gap = size.width * 0.16f
                val barHeight = size.height * 0.76f
                val top = (size.height - barHeight) / 2f
                val leftX = size.width / 2f - gap / 2f - barWidth
                drawRoundRect(
                    color = OnAccent,
                    topLeft = Offset(leftX, top),
                    size = Size(barWidth, barHeight),
                    cornerRadius = CornerRadius(barWidth * 0.35f),
                )
                drawRoundRect(
                    color = OnAccent,
                    topLeft = Offset(size.width / 2f + gap / 2f, top),
                    size = Size(barWidth, barHeight),
                    cornerRadius = CornerRadius(barWidth * 0.35f),
                )
            } else {
                val path = Path().apply {
                    moveTo(size.width * 0.22f, size.height * 0.12f)
                    lineTo(size.width * 0.86f, size.height * 0.5f)
                    lineTo(size.width * 0.22f, size.height * 0.88f)
                    close()
                }
                drawPath(path = path, color = OnAccent)
            }
        }
    }
}

@Composable
private fun TimeSignatureSheet(
    current: String,
    onSelect: (String) -> Unit,
) {
    val shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(PanelBg)
            .navigationBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(modifier = Modifier.height(10.dp))
        Box(
            modifier = Modifier
                .size(width = 36.dp, height = 4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Color(0xFF3A3F4A)),
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "选择拍号",
            color = TextPrimary,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(modifier = Modifier.height(18.dp))
        val rows = TIME_SIGNATURES.chunked(4)
        rows.forEachIndexed { rowIndex, rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                rowItems.forEach { signature ->
                    SignatureItem(
                        label = signature,
                        selected = signature == current,
                        onClick = { onSelect(signature) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            if (rowIndex < rows.lastIndex) {
                Spacer(modifier = Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun SignatureItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = modifier
            .height(44.dp)
            .clip(shape)
            .background(if (selected) AccentDarkBg else PanelBg)
            .border(1.dp, if (selected) Accent else BorderColor, shape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (selected) Accent else TextPrimary,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        )
    }
}

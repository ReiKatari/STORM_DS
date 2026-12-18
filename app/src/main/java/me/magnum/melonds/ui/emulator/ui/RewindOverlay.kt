package me.magnum.melonds.ui.emulator.ui

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Button
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.Icon
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import me.magnum.melonds.R
import me.magnum.melonds.ui.common.GamepadHint
import me.magnum.melonds.ui.common.GamepadHintsFooter
import me.magnum.melonds.ui.common.RequestInitialFocus
import me.magnum.melonds.ui.emulator.rewind.model.RewindSaveState
import me.magnum.melonds.ui.emulator.rewind.model.RewindWindow
import me.magnum.melonds.ui.theme.SpaceGrotesk
import me.magnum.melonds.ui.theme.WatermelonMono
import me.magnum.melonds.ui.theme.watermelon
import kotlin.time.Duration

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RewindOverlay(
    window: RewindWindow,
    onStateSelected: (RewindSaveState) -> Unit,
    onDismiss: () -> Unit,
    onResumeGame: (() -> Unit)? = null,
) {
    val colors = watermelon
    val context = LocalContext.current
    val accentColor = Color(me.magnum.melonds.ui.theme.AppThemeManager.getAccentColor())
    val firstFocusRequester = remember { FocusRequester() }
    val closeFocusRequester = remember { FocusRequester() }
    val states = remember(window) { window.rewindStates.sortedByDescending { it.frame } }
    var selectedIndex by remember(states) { mutableIntStateOf(0) }
    val selectedState = states.getOrNull(selectedIndex) ?: states.firstOrNull()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    BackHandler { onDismiss() }
    RequestInitialFocus(if (states.isEmpty()) closeFocusRequester else firstFocusRequester)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.88f))
            .systemBarsPadding()
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown) {
                    when (event.key) {
                        Key.ButtonB, Key.Back, Key.Escape -> {
                            onDismiss()
                            true
                        }
                        Key.DirectionLeft -> {
                            if (selectedIndex < states.lastIndex) {
                                selectedIndex++
                                scope.launch { listState.animateScrollToItem(selectedIndex) }
                            }
                            true
                        }
                        Key.DirectionRight -> {
                            if (selectedIndex > 0) {
                                selectedIndex--
                                scope.launch { listState.animateScrollToItem(selectedIndex) }
                            }
                            true
                        }
                        Key.ButtonL1 -> {
                            val target = (selectedIndex + 5).coerceAtMost(states.lastIndex)
                            selectedIndex = target
                            scope.launch { listState.animateScrollToItem(target) }
                            true
                        }
                        Key.ButtonR1 -> {
                            val target = (selectedIndex - 5).coerceAtLeast(0)
                            selectedIndex = target
                            scope.launch { listState.animateScrollToItem(target) }
                            true
                        }
                        else -> false
                    }
                } else {
                    false
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val isLandscape = androidx.compose.ui.platform.LocalConfiguration.current.orientation ==
            android.content.res.Configuration.ORIENTATION_LANDSCAPE
        Column(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .then(if (isLandscape) Modifier.fillMaxSize() else Modifier.fillMaxWidth())
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = if (isLandscape) 4.dp else 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Main Panel Card
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = isLandscape)
                    .fillMaxHeight(if (isLandscape) 1f else 0.86f)
                    .padding(vertical = 4.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.line, RoundedCornerShape(20.dp)),
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Header Bar
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.FastRewind,
                            contentDescription = null,
                            tint = colors.green,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.rewind),
                                color = colors.text,
                                fontFamily = SpaceGrotesk,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                            )
                            Text(
                                text = stringResource(R.string.v870_rewind_select_moment),
                                color = colors.text3,
                                fontSize = 11.sp,
                                maxLines = 1,
                            )
                        }
                        if (onResumeGame != null) {
                            Spacer(Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(colors.surface2)
                                    .border(1.dp, colors.green.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                                    .clickable(onClick = onResumeGame)
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Filled.PlayArrow,
                                        contentDescription = stringResource(R.string.pause_resume),
                                        tint = colors.green,
                                        modifier = Modifier.size(15.dp),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = stringResource(R.string.pause_resume_button),
                                        color = colors.green,
                                        fontFamily = SpaceGrotesk,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .focusRequester(closeFocusRequester)
                                .clip(CircleShape)
                                .clickable(onClick = onDismiss),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = stringResource(R.string.close),
                                tint = colors.text3,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    Box(Modifier.fillMaxWidth().height(1.dp).background(colors.line))

            if (states.isEmpty()) {
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(
                        text = stringResource(R.string.rewind),
                        color = colors.text3,
                        fontFamily = WatermelonMono,
                        fontSize = 13.sp,
                    )
                }
            } else {
                // Central High-Res Preview Area
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (selectedState != null) {
                        val previewBitmap = remember(selectedState) { runCatching { selectedState.screenshot }.getOrNull() }
                        val age = remember(selectedState) { window.getDeltaFromEmulationTimeToRewindState(selectedState) }
                        val isNow = selectedIndex == 0

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .aspectRatio(4f / 3f)
                                    .shadow(16.dp, RoundedCornerShape(14.dp))
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(colors.surface2)
                                    .border(2.dp, accentColor.copy(alpha = 0.85f), RoundedCornerShape(14.dp)),
                            ) {
                                if (previewBitmap != null) {
                                    Image(
                                        bitmap = previewBitmap.asImageBitmap(),
                                        contentDescription = null,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }

                                // Status pill on preview
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(bottom = 10.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color.Black.copy(alpha = 0.75f))
                                        .border(1.dp, accentColor.copy(alpha = 0.40f), RoundedCornerShape(8.dp))
                                        .padding(horizontal = 12.dp, vertical = 5.dp),
                                ) {
                                    Text(
                                        text = if (isNow) {
                                            "⏱️ ${stringResource(R.string.rewind_now)}"
                                        } else {
                                            "⏪ -${formatRewindAge(context, age)}"
                                        },
                                        color = if (isNow) Color(0xFF00FF66) else Color.White,
                                        fontFamily = WatermelonMono,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                    }
                }

                // Quick Jump Chips
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.v870_rewind_jump_label),
                        color = colors.text3,
                        fontSize = 11.sp,
                        fontFamily = WatermelonMono,
                    )
                    QuickJumpChip(label = stringResource(R.string.v870_rewind_jump_start), onClick = {
                        selectedIndex = states.lastIndex
                        scope.launch { listState.animateScrollToItem(states.lastIndex) }
                    })
                    if (states.size > 10) {
                        QuickJumpChip(label = stringResource(R.string.v870_rewind_jump_m15s), onClick = {
                            val target = (states.size / 2).coerceIn(0, states.lastIndex)
                            selectedIndex = target
                            scope.launch { listState.animateScrollToItem(target) }
                        })
                    }
                    QuickJumpChip(label = stringResource(R.string.v870_rewind_jump_now), onClick = {
                        selectedIndex = 0
                        scope.launch { listState.animateScrollToItem(0) }
                    })
                }

                // Horizontal Timeline Strip
                LazyRow(
                    state = listState,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(95.dp),
                ) {
                    itemsIndexed(states, key = { _, s -> s.frame }) { index, state ->
                        RewindTimelineCard(
                            window = window,
                            state = state,
                            index = index,
                            isSelected = index == selectedIndex,
                            accentColor = accentColor,
                            focusRequester = if (index == 0) firstFocusRequester else null,
                            onClick = {
                                selectedIndex = index
                                scope.launch { listState.animateScrollToItem(index) }
                            },
                            onRestoreState = { onStateSelected(state) },
                        )
                    }
                }

                // Action Button
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Button(
                        onClick = {
                            selectedState?.let { onStateSelected(it) }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            backgroundColor = accentColor,
                            contentColor = Color.Black,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.v870_rewind_restore_here),
                            fontFamily = SpaceGrotesk,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp,
                        )
                    }
                }
            }
        }
    }

            // Unified Bottom Center Back Arrow
            me.magnum.melonds.ui.common.UnifiedBackButton(
                onClick = onDismiss,
            )
        }
    }
}

@Composable
private fun QuickJumpChip(
    label: String,
    onClick: () -> Unit,
) {
    val colors = watermelon
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(colors.surface2)
            .border(0.8.dp, colors.line, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(
            text = label,
            color = colors.text,
            fontSize = 10.sp,
            fontFamily = WatermelonMono,
            fontWeight = FontWeight.Medium,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RewindTimelineCard(
    window: RewindWindow,
    state: RewindSaveState,
    index: Int,
    isSelected: Boolean,
    accentColor: Color,
    focusRequester: FocusRequester?,
    onClick: () -> Unit,
    onRestoreState: () -> Unit,
) {
    val colors = watermelon
    val context = LocalContext.current
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val shape = RoundedCornerShape(8.dp)
    val isMostRecent = index == 0
    val bitmap = remember(state) { runCatching { state.screenshot }.getOrNull() }
    val age = remember(state) { window.getDeltaFromEmulationTimeToRewindState(state) }

    val scale by animateFloatAsState(
        targetValue = if (isSelected || isFocused) 1.06f else 0.95f,
        animationSpec = spring(stiffness = 5000f),
        label = "scale",
    )

    Box(
        modifier = Modifier
            .scale(scale)
            .width(96.dp)
            .aspectRatio(4f / 3f)
            .let { if (focusRequester != null) it.focusRequester(focusRequester) else it }
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown &&
                    (event.key == Key.ButtonA || event.key == Key.Enter || event.key == Key.NumPadEnter)
                ) {
                    onRestoreState()
                    true
                } else {
                    false
                }
            }
            .shadow(if (isSelected) 8.dp else 2.dp, shape)
            .clip(shape)
            .background(colors.surface2)
            .border(
                width = if (isSelected || isFocused) 2.dp else 1.dp,
                color = when {
                    isSelected -> accentColor
                    isFocused -> Color.White
                    isMostRecent -> Color(0xFF00FF66).copy(alpha = 0.6f)
                    else -> colors.line
                },
                shape = shape,
            )
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Bottom timestamp overlay
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                    )
                )
                .padding(horizontal = 4.dp, vertical = 2.dp),
        ) {
            Text(
                text = if (isMostRecent) {
                    stringResource(R.string.rewind_now)
                } else {
                    "-" + formatRewindAge(context, age)
                },
                color = if (isSelected) accentColor else Color.White,
                fontFamily = WatermelonMono,
                fontSize = 8.sp,
                lineHeight = 9.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
    }
}

private fun formatRewindAge(context: Context, duration: Duration): String {
    val totalSeconds = duration.inWholeMilliseconds / 1000.0
    return if (totalSeconds >= 60) {
        val minutes = (totalSeconds / 60).toInt()
        val seconds = totalSeconds % 60
        context.getString(R.string.rewind_time_minutes_seconds, minutes, "%.1f".format(seconds))
    } else {
        context.getString(R.string.rewind_time_seconds, "%.1f".format(totalSeconds))
    }
}

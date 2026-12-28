package me.magnum.melonds.ui.settings.dialogs

import android.app.Dialog
import android.content.Context
import android.graphics.Color as AndroidColor
import android.graphics.drawable.ColorDrawable
import android.view.ViewGroup
import android.view.Window
import androidx.activity.ComponentDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Checkbox
import androidx.compose.material.CheckboxDefaults
import androidx.compose.material.Icon
import androidx.compose.material.Slider
import androidx.compose.material.SliderDefaults
import androidx.compose.material.Switch
import androidx.compose.material.SwitchDefaults
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.magnum.melonds.R
import me.magnum.melonds.ui.common.StormSettingsIconBadge
import me.magnum.melonds.ui.common.StormTvCalibrationFullscreenDialog
import me.magnum.melonds.ui.common.TvCalibrationMode
import me.magnum.melonds.extensions.ApplyImmersiveDialogWindow
import me.magnum.melonds.extensions.applyImmersiveFullscreen
import me.magnum.melonds.extensions.showImmersive
import me.magnum.melonds.ui.theme.LocalWatermelonColors
import me.magnum.melonds.ui.theme.MelonTheme
import me.magnum.melonds.ui.theme.SpaceGrotesk
import me.magnum.melonds.ui.theme.WatermelonMono

fun showSettingsComposeDialog(
    context: Context,
    onDismiss: (() -> Unit)? = null,
    content: @Composable (dismiss: () -> Unit) -> Unit
): Dialog {
    val dialog = ComponentDialog(context, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
    dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
    dialog.window?.apply {
        setBackgroundDrawable(ColorDrawable(AndroidColor.TRANSPARENT))
        setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        applyImmersiveFullscreen()
    }
    dialog.setOnShowListener {
        dialog.window?.applyImmersiveFullscreen()
    }

    val lifecycleOwner = context as? LifecycleOwner
    val lifecycleObserver = if (lifecycleOwner != null) {
        object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                if (dialog.isShowing) {
                    dialog.dismiss()
                }
            }
        }.also { lifecycleOwner.lifecycle.addObserver(it) }
    } else {
        null
    }
    dialog.setOnDismissListener {
        if (lifecycleOwner != null && lifecycleObserver != null) {
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
        }
        onDismiss?.invoke()
    }

    val composeView = ComposeView(context).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent {
            MelonTheme {
                content { dialog.dismiss() }
            }
        }
    }

    dialog.setContentView(composeView)
    dialog.showImmersive()
    return dialog
}

@Composable
fun SettingsDialogScaffold(
    title: String,
    subtitle: String? = null,
    icon: ImageVector = Icons.Filled.Tune,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalWatermelonColors.current
    ApplyImmersiveDialogWindow()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = if (colors.isDark) 0.82f else 0.65f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { onDismiss() },
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 16.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { /* consume inner clicks */ },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Main Panel Card (Header + Content)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .fillMaxHeight(0.85f)
                    .padding(start = 14.dp, end = 14.dp, top = 20.dp, bottom = 12.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(colors.surface)
                    .border(1.2.dp, colors.line, RoundedCornerShape(20.dp)),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Header Bar
                    Row(
                        verticalAlignment = Alignment.Top,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 12.dp),
                    ) {
                        StormSettingsIconBadge(icon = icon, size = 36.dp, iconSize = 20.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title,
                                color = colors.text,
                                fontFamily = SpaceGrotesk,
                                fontSize = 16.sp,
                                lineHeight = 20.sp,
                                fontWeight = FontWeight.Bold,
                                softWrap = true,
                            )
                            if (subtitle != null) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = subtitle,
                                    color = colors.text2,
                                    fontFamily = SpaceGrotesk,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    softWrap = true,
                                )
                            }
                        }
                    }

                    // Divider
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(colors.line)
                    )

                    // Body
                    content()
                }
            }

            // Unified Bottom Circular Back Arrow
            me.magnum.melonds.ui.common.UnifiedBackButton(
                onClick = onDismiss,
            )
        }
    }
}

@Composable
fun SettingsChoiceDialogContent(
    title: String,
    subtitle: String? = null,
    icon: ImageVector = Icons.Filled.Tune,
    options: List<CharSequence>,
    values: List<CharSequence>,
    selectedValue: String?,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalWatermelonColors.current

    SettingsDialogScaffold(
        title = title,
        subtitle = subtitle,
        icon = icon,
        onDismiss = onDismiss,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            options.forEachIndexed { index, option ->
                // Skip entries without a matching value so a label is never saved as the value
                val optVal = values.getOrNull(index)?.toString() ?: return@forEachIndexed
                val isSelected = optVal == selectedValue
                val shape = RoundedCornerShape(12.dp)

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 46.dp)
                        .clip(shape)
                        .background(if (isSelected) colors.greenDim else colors.surface2)
                        .border(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) colors.green.copy(alpha = 0.75f) else colors.line,
                            shape = shape,
                        )
                        .clickable {
                            onSelect(optVal)
                            onDismiss()
                        }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = option.toString(),
                        color = colors.text,
                        fontFamily = SpaceGrotesk,
                        fontSize = 14.sp,
                        lineHeight = 19.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        softWrap = true,
                        modifier = Modifier.weight(1f),
                    )

                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = null,
                            tint = colors.green,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsEditTextDialogContent(
    title: String,
    subtitle: String? = null,
    icon: ImageVector = Icons.Filled.Edit,
    currentText: String,
    isPassword: Boolean = false,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalWatermelonColors.current
    var textValue by remember { mutableStateOf(currentText) }

    SettingsDialogScaffold(
        title = title,
        subtitle = subtitle,
        icon = icon,
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surface2)
                    .border(1.2.dp, colors.line, RoundedCornerShape(12.dp))
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                BasicTextField(
                    value = textValue,
                    onValueChange = { textValue = it },
                    textStyle = TextStyle(
                        color = colors.text,
                        fontFamily = SpaceGrotesk,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    cursorBrush = SolidColor(colors.green),
                    singleLine = true,
                    visualTransformation = if (isPassword) {
                        androidx.compose.ui.text.input.PasswordVisualTransformation()
                    } else {
                        androidx.compose.ui.text.input.VisualTransformation.None
                    },
                    keyboardOptions = if (isPassword) {
                        androidx.compose.foundation.text.KeyboardOptions(
                            keyboardType = androidx.compose.ui.text.input.KeyboardType.Password,
                        )
                    } else {
                        androidx.compose.foundation.text.KeyboardOptions.Default
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.green)
                    .clickable {
                        onConfirm(textValue)
                        onDismiss()
                    }
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.ok),
                    color = colors.bg,
                    fontFamily = SpaceGrotesk,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
fun SettingsMultiChoiceDialogContent(
    title: String,
    subtitle: String? = null,
    icon: ImageVector = Icons.Filled.Checklist,
    options: List<CharSequence>,
    values: List<CharSequence>,
    selectedValues: Set<String>,
    onConfirm: (Set<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalWatermelonColors.current
    val currentSelected = remember { mutableStateMapOf<String, Boolean>().apply {
        values.forEach { v -> this[v.toString()] = v.toString() in selectedValues }
    } }

    SettingsDialogScaffold(
        title = title,
        subtitle = subtitle,
        icon = icon,
        onDismiss = onDismiss,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            options.forEachIndexed { index, option ->
                // Skip entries without a matching value so a label is never saved as the value
                val optVal = values.getOrNull(index)?.toString() ?: return@forEachIndexed
                val isChecked = currentSelected[optVal] == true
                val shape = RoundedCornerShape(12.dp)

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 46.dp)
                        .clip(shape)
                        .background(if (isChecked) colors.greenDim else colors.surface2)
                        .border(
                            width = if (isChecked) 1.5.dp else 1.dp,
                            color = if (isChecked) colors.green.copy(alpha = 0.75f) else colors.line,
                            shape = shape,
                        )
                        .clickable {
                            currentSelected[optVal] = !isChecked
                        }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Checkbox(
                        checked = isChecked,
                        onCheckedChange = { currentSelected[optVal] = it },
                        colors = CheckboxDefaults.colors(
                            checkedColor = colors.green,
                            uncheckedColor = colors.text3,
                            checkmarkColor = colors.bg,
                        ),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = option.toString(),
                        color = colors.text,
                        fontFamily = SpaceGrotesk,
                        fontSize = 14.sp,
                        lineHeight = 19.sp,
                        fontWeight = if (isChecked) FontWeight.Bold else FontWeight.Medium,
                        softWrap = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            Spacer(Modifier.height(6.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.green)
                    .clickable {
                        val result = currentSelected.filter { it.value }.keys.toSet()
                        onConfirm(result)
                        onDismiss()
                    }
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.ok),
                    color = colors.bg,
                    fontFamily = SpaceGrotesk,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
fun SettingsSeekBarDialogContent(
    title: String,
    subtitle: String? = null,
    icon: ImageVector = Icons.Filled.Tune,
    currentValue: Int,
    minValue: Int,
    maxValue: Int,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalWatermelonColors.current
    var sliderValue by remember { mutableFloatStateOf(currentValue.toFloat()) }

    SettingsDialogScaffold(
        title = title,
        subtitle = subtitle,
        icon = icon,
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = sliderValue.toInt().toString(),
                color = colors.green,
                fontFamily = SpaceGrotesk,
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )

            Slider(
                value = sliderValue,
                onValueChange = { sliderValue = it },
                valueRange = minValue.toFloat()..maxValue.toFloat(),
                colors = SliderDefaults.colors(
                    thumbColor = colors.green,
                    activeTrackColor = colors.green,
                    inactiveTrackColor = colors.line,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.green)
                    .clickable {
                        onConfirm(sliderValue.toInt())
                        onDismiss()
                    }
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.ok),
                    color = colors.bg,
                    fontFamily = SpaceGrotesk,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

fun showSettingsRewindDialog(context: Context, onUpdated: (() -> Unit)? = null): Dialog {
    return showSettingsComposeDialog(context = context, onDismiss = onUpdated) { dismiss ->
        SettingsRewindDialogContent(
            context = context,
            onDismiss = dismiss,
        )
    }
}

@Composable
fun SettingsRewindDialogContent(
    context: Context,
    onDismiss: () -> Unit,
) {
    val colors = LocalWatermelonColors.current
    val sharedPreferences = remember { androidx.preference.PreferenceManager.getDefaultSharedPreferences(context) }

    var isRewindEnabled by remember {
        mutableStateOf(sharedPreferences.getBoolean("enable_rewind", false))
    }
    var rewindPeriod by remember {
        mutableIntStateOf(sharedPreferences.getInt("rewind_period", 10).coerceIn(1, 60))
    }
    var rewindWindow by remember {
        mutableIntStateOf(sharedPreferences.getInt("rewind_window", 6).coerceIn(1, 30))
    }
    var rewindSpeed by remember {
        mutableFloatStateOf(
            runCatching { sharedPreferences.getFloat("rewind_speed", 1.0f) }.getOrDefault(1.0f).coerceIn(0.5f, 4.0f)
        )
    }

    val maxStates = (rewindWindow * 10) / rewindPeriod
    val approxMemoryMb = maxStates * 20

    SettingsDialogScaffold(
        title = stringResource(R.string.rewind_dialog_title),
        subtitle = stringResource(R.string.rewind_dialog_subtitle),
        icon = Icons.Filled.Schedule,
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Enable Rewind Card
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surface2)
                    .border(1.dp, if (isRewindEnabled) colors.green else colors.line, RoundedCornerShape(12.dp))
                    .clickable {
                        isRewindEnabled = !isRewindEnabled
                        sharedPreferences.edit().putBoolean("enable_rewind", isRewindEnabled).apply()
                    }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.rewind_enable_title),
                        color = colors.text,
                        fontFamily = SpaceGrotesk,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = if (isRewindEnabled) stringResource(R.string.rewind_status_enabled) else stringResource(R.string.rewind_status_disabled),
                        color = colors.text3,
                        fontFamily = WatermelonMono,
                        fontSize = 10.sp,
                    )
                }
                Checkbox(
                    checked = isRewindEnabled,
                    onCheckedChange = {
                        isRewindEnabled = it
                        sharedPreferences.edit().putBoolean("enable_rewind", isRewindEnabled).apply()
                    },
                    colors = CheckboxDefaults.colors(
                        checkedColor = colors.green,
                        uncheckedColor = colors.text3,
                        checkmarkColor = colors.bg,
                    ),
                )
            }

            if (isRewindEnabled) {
                // Rewind Period (Save Interval) Slider Card
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surface2)
                        .border(1.dp, colors.line, RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.rewind_save_interval),
                            color = colors.text,
                            fontFamily = SpaceGrotesk,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = stringResource(R.string.seconds_short, rewindPeriod),
                            color = colors.green,
                            fontFamily = WatermelonMono,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Slider(
                        value = rewindPeriod.toFloat(),
                        onValueChange = {
                            rewindPeriod = it.toInt()
                            sharedPreferences.edit().putInt("rewind_period", rewindPeriod).apply()
                        },
                        valueRange = 1f..60f,
                        colors = SliderDefaults.colors(
                            thumbColor = colors.green,
                            activeTrackColor = colors.green,
                            inactiveTrackColor = colors.line,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                // Rewind Window (Buffer Length) Slider Card
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surface2)
                        .border(1.dp, colors.line, RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.rewind_history_depth),
                            color = colors.text,
                            fontFamily = SpaceGrotesk,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = stringResource(R.string.seconds_short, rewindWindow * 10),
                            color = colors.green,
                            fontFamily = WatermelonMono,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Slider(
                        value = rewindWindow.toFloat(),
                        onValueChange = {
                            rewindWindow = it.toInt()
                            sharedPreferences.edit().putInt("rewind_window", rewindWindow).apply()
                        },
                        valueRange = 1f..30f,
                        colors = SliderDefaults.colors(
                            thumbColor = colors.green,
                            activeTrackColor = colors.green,
                            inactiveTrackColor = colors.line,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                // Rewind Speed Selector (0.5x .. 4x)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surface2)
                        .border(1.dp, colors.line, RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.rewind_speed_title),
                        color = colors.text,
                        fontFamily = SpaceGrotesk,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf(0.5f to "0.5x", 1.0f to "1x", 2.0f to "2x", 3.0f to "3x", 4.0f to "4x").forEach { (speedVal, label) ->
                            val selected = kotlin.math.abs(rewindSpeed - speedVal) < 0.05f
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(34.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (selected) colors.green else colors.surface3)
                                    .border(1.dp, if (selected) colors.green else colors.line, RoundedCornerShape(8.dp))
                                    .clickable {
                                        rewindSpeed = speedVal
                                        sharedPreferences.edit().putFloat("rewind_speed", speedVal).apply()
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = label,
                                    color = if (selected) colors.bg else colors.text,
                                    fontFamily = WatermelonMono,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }

                // Memory Info Card
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surface2.copy(alpha = 0.6f))
                        .border(1.dp, colors.line, RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Info,
                        contentDescription = null,
                        tint = colors.text3,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.rewind_memory_estimate, approxMemoryMb, maxStates),
                        color = colors.text2,
                        fontFamily = SpaceGrotesk,
                        fontSize = 11.sp,
                    )
                }
            }
        }
    }
}

@Composable
fun SettingsRetroAchievementsLoginDialogContent(
    existingUsername: String?,
    onLogin: (username: String, password: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalWatermelonColors.current
    var username by rememberSaveable { mutableStateOf(existingUsername.orEmpty()) }
    var password by rememberSaveable { mutableStateOf("") }
    var passwordVisible by rememberSaveable { mutableStateOf(false) }

    SettingsDialogScaffold(
        title = stringResource(R.string.login_with_retro_achievements),
        subtitle = stringResource(R.string.retroachievements_login_summary),
        icon = Icons.Filled.EmojiEvents,
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Username Field
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.username),
                    color = colors.text2,
                    fontFamily = SpaceGrotesk,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surface2)
                        .border(
                            width = 1.2.dp,
                            color = if (username.isNotEmpty()) colors.green.copy(alpha = 0.65f) else colors.line,
                            shape = RoundedCornerShape(12.dp),
                        )
                        .padding(horizontal = 14.dp, vertical = 13.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Person,
                        contentDescription = null,
                        tint = colors.green,
                        modifier = Modifier.size(19.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (username.isEmpty()) {
                            Text(
                                text = stringResource(R.string.username),
                                color = colors.text3,
                                fontFamily = SpaceGrotesk,
                                fontSize = 14.5.sp,
                            )
                        }
                        BasicTextField(
                            value = username,
                            onValueChange = { username = it },
                            textStyle = TextStyle(
                                color = colors.text,
                                fontFamily = SpaceGrotesk,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                            cursorBrush = SolidColor(colors.green),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            // Password Field
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.password),
                    color = colors.text2,
                    fontFamily = SpaceGrotesk,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surface2)
                        .border(
                            width = 1.2.dp,
                            color = if (password.isNotEmpty()) colors.green.copy(alpha = 0.65f) else colors.line,
                            shape = RoundedCornerShape(12.dp),
                        )
                        .padding(horizontal = 14.dp, vertical = 13.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = null,
                        tint = colors.green,
                        modifier = Modifier.size(19.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (password.isEmpty()) {
                            Text(
                                text = stringResource(R.string.password),
                                color = colors.text3,
                                fontFamily = SpaceGrotesk,
                                fontSize = 14.5.sp,
                            )
                        }
                        BasicTextField(
                            value = password,
                            onValueChange = { password = it },
                            textStyle = TextStyle(
                                color = colors.text,
                                fontFamily = SpaceGrotesk,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                            cursorBrush = SolidColor(colors.green),
                            singleLine = true,
                            visualTransformation = if (passwordVisible) {
                                androidx.compose.ui.text.input.VisualTransformation.None
                            } else {
                                androidx.compose.ui.text.input.PasswordVisualTransformation()
                            },
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                autoCorrectEnabled = false,
                                keyboardType = androidx.compose.ui.text.input.KeyboardType.Password,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Icon(
                        imageVector = if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                        contentDescription = null,
                        tint = colors.text3,
                        modifier = Modifier
                            .size(20.dp)
                            .clickable { passwordVisible = !passwordVisible },
                    )
                }
            }

            Spacer(Modifier.height(4.dp))

            // Action Buttons Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surface2)
                        .border(1.dp, colors.line, RoundedCornerShape(12.dp))
                        .clickable { onDismiss() }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.cancel),
                        color = colors.text2,
                        fontFamily = SpaceGrotesk,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.green)
                        .clickable {
                            onLogin(username.trim(), password)
                            onDismiss()
                        }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.login),
                        color = colors.bg,
                        fontFamily = SpaceGrotesk,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
fun SettingsConfirmDialogContent(
    title: String,
    message: String,
    confirmText: String,
    cancelText: String? = null,
    icon: ImageVector = Icons.Filled.EmojiEvents,
    isDestructive: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalWatermelonColors.current
    val actionColor = if (isDestructive) colors.red else colors.green

    SettingsDialogScaffold(
        title = title,
        icon = icon,
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = message,
                color = colors.text2,
                fontFamily = SpaceGrotesk,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (cancelText != null) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.surface2)
                            .border(1.dp, colors.line, RoundedCornerShape(12.dp))
                            .clickable { onDismiss() }
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = cancelText,
                            color = colors.text2,
                            fontFamily = SpaceGrotesk,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(actionColor)
                        .clickable {
                            onConfirm()
                            onDismiss()
                        }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = confirmText,
                        color = if (isDestructive) Color.White else colors.bg,
                        fontFamily = SpaceGrotesk,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

fun showUnifiedSkinBezelDialog(context: Context, onDismiss: (() -> Unit)? = null): Dialog {
    return showSettingsComposeDialog(context = context, onDismiss = onDismiss) { dismiss ->
        UnifiedSkinBezelDialog(onDismiss = dismiss)
    }
}

@Composable
fun UnifiedSkinBezelDialog(onDismiss: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val colors = LocalWatermelonColors.current
    val prefs = remember(context) { androidx.preference.PreferenceManager.getDefaultSharedPreferences(context) }

    var autoOrient by remember { mutableStateOf(prefs.getBoolean("auto_skin_bezel_orientation", false)) }
    var skinEnabled by remember { mutableStateOf(prefs.getBoolean("video_console_skin_enabled", false)) }
    var skinStyle by remember { mutableStateOf(prefs.getString("video_console_skin_type", "ds_lite_crimson_black") ?: "ds_lite_crimson_black") }
    var bezelEnabled by remember { mutableStateOf(prefs.getBoolean("video_bezel_enabled", false)) }
    var bezelStyle by remember { mutableStateOf(prefs.getString("video_bezel_type", "hardware_art") ?: "hardware_art") }

    val skinEntries = stringArrayResource(R.array.console_skin_entries_v792)
    val skinValues = stringArrayResource(R.array.console_skin_values_v792)
    val bezelEntries = stringArrayResource(R.array.console_bezel_entries)
    val bezelValues = stringArrayResource(R.array.console_bezel_values)

    SettingsDialogScaffold(
        title = stringResource(R.string.skin_bezel_unified_title),
        subtitle = stringResource(R.string.skin_bezel_unified_desc),
        icon = Icons.Filled.Palette,
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surface2)
                    .border(1.dp, colors.line, RoundedCornerShape(12.dp))
                    .clickable {
                        val next = !autoOrient
                        autoOrient = next
                        if (!next) {
                            skinEnabled = false
                            bezelEnabled = false
                            prefs.edit()
                                .putBoolean("auto_skin_bezel_orientation", false)
                                .putBoolean("video_console_skin_enabled", false)
                                .putBoolean("video_bezel_enabled", false)
                                .apply()
                        } else {
                            skinEnabled = true
                            bezelEnabled = true
                            prefs.edit()
                                .putBoolean("auto_skin_bezel_orientation", true)
                                .putBoolean("video_console_skin_enabled", true)
                                .putBoolean("video_bezel_enabled", true)
                                .putBoolean("video_oled_battery_saver", false)
                                .apply()
                        }
                    }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.auto_skin_bezel_title),
                        color = colors.text,
                        fontFamily = SpaceGrotesk,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = stringResource(R.string.skin_bezel_auto_cascade_hint),
                        color = colors.text2,
                        fontFamily = SpaceGrotesk,
                        fontSize = 11.sp,
                    )
                }
                Switch(
                    checked = autoOrient,
                    onCheckedChange = null,
                    colors = SwitchDefaults.colors(checkedThumbColor = colors.green, checkedTrackColor = colors.greenDim),
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surface2)
                    .border(1.dp, colors.line, RoundedCornerShape(12.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            val next = !skinEnabled
                            skinEnabled = next
                            if (next && !autoOrient && bezelEnabled) {
                                bezelEnabled = false
                                prefs.edit().putBoolean("video_bezel_enabled", false).apply()
                            }
                            prefs.edit().putBoolean("video_console_skin_enabled", next).putBoolean("video_oled_battery_saver", false).apply()
                        },
                ) {
                    Text(
                        text = stringResource(R.string.video_console_skin_title),
                        color = colors.text,
                        fontFamily = SpaceGrotesk,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = skinEnabled,
                        onCheckedChange = null,
                        colors = SwitchDefaults.colors(checkedThumbColor = colors.green, checkedTrackColor = colors.greenDim),
                    )
                }
                if (skinEnabled) {
                    skinValues.forEachIndexed { idx, valueKey ->
                        val label = skinEntries.getOrNull(idx) ?: valueKey
                        val selected = skinStyle == valueKey
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (selected) colors.greenDim else colors.bg)
                                .border(1.dp, if (selected) colors.green else colors.line, RoundedCornerShape(9.dp))
                                .clickable {
                                    skinStyle = valueKey
                                    prefs.edit().putString("video_console_skin_type", valueKey).apply()
                                }
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                        ) {
                            Text(
                                text = label,
                                color = if (selected) colors.green else colors.text,
                                fontFamily = SpaceGrotesk,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surface2)
                    .border(1.dp, colors.line, RoundedCornerShape(12.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            val next = !bezelEnabled
                            bezelEnabled = next
                            if (next && !autoOrient && skinEnabled) {
                                skinEnabled = false
                                prefs.edit().putBoolean("video_console_skin_enabled", false).apply()
                            }
                            prefs.edit().putBoolean("video_bezel_enabled", next).putBoolean("video_oled_battery_saver", false).apply()
                        },
                ) {
                    Text(
                        text = stringResource(R.string.video_bezel_title),
                        color = colors.text,
                        fontFamily = SpaceGrotesk,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = bezelEnabled,
                        onCheckedChange = null,
                        colors = SwitchDefaults.colors(checkedThumbColor = colors.green, checkedTrackColor = colors.greenDim),
                    )
                }
                if (bezelEnabled) {
                    bezelValues.forEachIndexed { idx, valueKey ->
                        val label = bezelEntries.getOrNull(idx) ?: valueKey
                        val selected = bezelStyle == valueKey
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (selected) colors.greenDim else colors.bg)
                                .border(1.dp, if (selected) colors.green else colors.line, RoundedCornerShape(9.dp))
                                .clickable {
                                    bezelStyle = valueKey
                                    prefs.edit().putString("video_bezel_type", valueKey).apply()
                                }
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                        ) {
                            Text(
                                text = label,
                                color = if (selected) colors.green else colors.text,
                                fontFamily = SpaceGrotesk,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

fun showTvCalibrationDialog(context: Context, onDismiss: (() -> Unit)? = null): Dialog {
    return showSettingsComposeDialog(context = context, onDismiss = onDismiss) { dismiss ->
        val prefs = remember(context) { androidx.preference.PreferenceManager.getDefaultSharedPreferences(context) }
        val initMode = remember { TvCalibrationMode.fromId(prefs.getString("tv_calibration_mode", TvCalibrationMode.WHITE_SNOW.id)) }
        val initBg = remember { prefs.getBoolean("tv_calibration_background", false) }
        var latestMode by remember { mutableStateOf(if (initMode == TvCalibrationMode.OFF) TvCalibrationMode.WHITE_SNOW else initMode) }
        StormTvCalibrationFullscreenDialog(
            initialMode = latestMode,
            backgroundEnabled = initBg,
            onSelectMode = { mode ->
                latestMode = mode
                prefs.edit().putString("tv_calibration_mode", mode.id).commit()
            },
            onToggleBackground = { bg ->
                val ed = prefs.edit().putBoolean("tv_calibration_background", bg)
                if (bg) {
                    ed.putString("tv_calibration_mode", if (latestMode == TvCalibrationMode.OFF) TvCalibrationMode.WHITE_SNOW.id else latestMode.id)
                }
                ed.commit()
            },
            onDismiss = dismiss,
            titleText = stringResource(R.string.tv_calibration_title),
            backgroundToggleLabel = stringResource(R.string.tv_calibration_bg_toggle),
            hudHintText = stringResource(R.string.tv_calibration_hud_hint),
            closeLabel = stringResource(R.string.close),
        )
    }
}
package me.magnum.melonds.ui.romlist

import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.magnum.melonds.R
import me.magnum.melonds.ui.common.StormModalDialog
import me.magnum.melonds.ui.settings.dialogs.showSettingsComposeDialog
import me.magnum.melonds.ui.theme.MelonTheme
import me.magnum.melonds.ui.theme.LocalWatermelonColors

fun showStoragePermissionPromptDialog(
    activity: AppCompatActivity,
    onLater: () -> Unit,
    onGrant: () -> Unit,
) {
    if (activity.isFinishing || activity.isDestroyed) return
    var actionTaken = false
    showSettingsComposeDialog(
        context = activity,
        onDismiss = {
            if (!actionTaken) {
                actionTaken = true
                onLater()
            }
        },
    ) { dismiss ->
        MelonTheme {
            val colors = LocalWatermelonColors.current
            StormModalDialog(
                onDismissRequest = {
                    if (!actionTaken) {
                        actionTaken = true
                        onLater()
                    }
                    dismiss()
                },
                backgroundColor = colors.surface,
                contentColor = colors.text,
                title = {
                    Text(
                        text = stringResource(R.string.storage_all_files_dialog_title),
                        color = colors.text,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                text = {
                    Text(
                        text = stringResource(R.string.storage_all_files_dialog_message),
                        color = colors.text2,
                        fontSize = 13.5.sp,
                        lineHeight = 19.sp,
                    )
                },
                buttons = {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.surface2)
                                .border(1.dp, colors.line, RoundedCornerShape(12.dp))
                                .clickable {
                                    actionTaken = true
                                    onLater()
                                    dismiss()
                                }
                                .padding(horizontal = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(R.string.storage_all_files_dialog_later),
                                color = colors.text,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.green)
                                .clickable {
                                    actionTaken = true
                                    onGrant()
                                    dismiss()
                                }
                                .padding(horizontal = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(R.string.storage_all_files_dialog_allow),
                                color = Color(0xFF05060A),
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                },
            )
        }
    }
}

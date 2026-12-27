package me.magnum.melonds.ui.emulator

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Checkbox
import androidx.compose.material.CheckboxDefaults
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.LinearProgressIndicator
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.magnum.melonds.R

@Composable
internal fun StormWalkthroughTabContent(
    modifier: Modifier,
    context: Context,
    d: WalkthroughData?,
    loading: Boolean,
    loadingBatch: Boolean,
    errorMsg: String,
    prefs: WalkthroughPrefs,
    q: String,
    expandedIds: Set<String>,
    accent: Color,
    txtColor: Color,
    mutedColor: Color,
    isRaHardcore: Boolean,
    onRetry: () -> Unit,
    onToggleExpand: (String) -> Unit,
    onUpdatePrefs: (WalkthroughPrefs) -> Unit,
    onLoadChapter: (String) -> Unit,
    onLoadBatch: (Int) -> Unit,
    onApplyCheat: ((title: String, code: String) -> Boolean)?,
) {
    fun updatePrefs(next: WalkthroughPrefs) = onUpdatePrefs(next)
    fun triggerFetch(_force: Boolean) = onRetry()
    fun loadSingleChapter(wikiPage: String) = onLoadChapter(wikiPage)
    fun loadBatchChapters(count: Int) = onLoadBatch(count)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
                when {
                    loading -> {
                        Box(modifier = Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                CircularProgressIndicator(color = accent, strokeWidth = 2.5.dp, modifier = Modifier.size(26.dp))
                                Text(stringResource(R.string.storm_walkthrough_loading), color = mutedColor, fontSize = 11.5.sp)
                            }
                        }
                    }
                    errorMsg.isNotBlank() && d == null -> {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(errorMsg, color = Color(0xFFFCA5A5), fontSize = 11.5.sp)
                            Text(
                                text = stringResource(R.string.storm_walkthrough_retry),
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(accent)
                                    .clickable { triggerFetch(true) }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                    d != null && prefs.lastTab == "guide" -> {
                        if (d.summary.isNotBlank()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(Color.White.copy(alpha = 0.07f))
                                    .padding(9.dp),
                            ) {
                                Text(d.sourceLabel + if (d.cached) " - cache" else "", color = accent, fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold)
                                Text(d.summary, color = txtColor, fontSize = prefs.fontSizeSp.sp, lineHeight = (prefs.fontSizeSp + 4f).sp)
                            }
                        }
                        if (d.tips.isNotEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(Color.White.copy(alpha = 0.07f))
                                    .padding(9.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Text(stringResource(R.string.storm_walkthrough_tips), color = txtColor, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                d.tips.forEach { tip ->
                                    Text("- $tip", color = mutedColor, fontSize = (prefs.fontSizeSp - 0.5f).sp)
                                }
                            }
                        }
                        if (d.chapters.isNotEmpty()) {
                            val pct = (prefs.completedChapters.size.toFloat() / d.chapters.size.toFloat()).coerceIn(0f, 1f)
                            LinearProgressIndicator(
                                progress = pct,
                                color = accent,
                                backgroundColor = Color.White.copy(alpha = 0.14f),
                                modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(99.dp)),
                            )
                        }
                        val filtered = d.chapters.filter { ch ->
                            q.isEmpty() || ch.title.lowercase().contains(q) || ch.content.lowercase().contains(q) || ch.stage.lowercase().contains(q)
                        }
                        filtered.forEach { ch ->
                            val isOpen = expandedIds.contains(ch.id)
                            val isDone = prefs.completedChapters.contains(ch.id)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(Color.White.copy(alpha = if (isDone) 0.04f else 0.07f))
                                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(9.dp)),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            onToggleExpand(ch.id)
                                        }
                                        .padding(horizontal = 6.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Checkbox(
                                        checked = isDone,
                                        onCheckedChange = { checked ->
                                            val next = if (checked) prefs.completedChapters + ch.id else prefs.completedChapters - ch.id
                                            updatePrefs(prefs.copy(completedChapters = next))
                                        },
                                        colors = CheckboxDefaults.colors(checkedColor = accent, uncheckedColor = mutedColor),
                                        modifier = Modifier.size(22.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (ch.stage.isNotBlank()) "[${ch.stage}] ${ch.title}" else ch.title,
                                        color = txtColor,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(if (isOpen) "-" else "+", color = mutedColor, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp))
                                }
                                if (isOpen) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, bottom = 9.dp),
                                        verticalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        if (ch.loaded && ch.content.isNotBlank()) {
                                            Text(ch.content, color = txtColor, fontSize = prefs.fontSizeSp.sp, lineHeight = (prefs.fontSizeSp + 4.5f).sp)
                                        }
                                        if (ch.bossTip.isNotBlank()) {
                                            Text(
                                                text = "Boss: ${ch.bossTip}",
                                                color = Color(0xFFFDE68A),
                                                fontSize = (prefs.fontSizeSp - 0.5f).sp,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(Color(0x33F59E0B))
                                                    .padding(6.dp),
                                            )
                                        }
                                        if (!ch.loaded && ch.wikiPage.isNotBlank()) {
                                            Text(
                                                text = stringResource(R.string.storm_walkthrough_load_chapter),
                                                color = Color.White,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(accent)
                                                    .clickable { loadSingleChapter(ch.wikiPage) }
                                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        val pending = d.chapters.count { !it.loaded && it.wikiPage.isNotBlank() }
                        if (pending > 0) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color.White.copy(alpha = 0.12f))
                                    .clickable(enabled = !loadingBatch) { loadBatchChapters(12) }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = if (loadingBatch) stringResource(R.string.storm_walkthrough_loading) else "+12 ($pending)",
                                    color = txtColor,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                        if (d.maps.isNotEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(Color.White.copy(alpha = 0.06f))
                                    .padding(9.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(stringResource(R.string.storm_walkthrough_maps), color = accent, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                d.maps.forEach { m ->
                                    Text("[${m.stage}] ${m.title}: ${m.desc}", color = mutedColor, fontSize = (prefs.fontSizeSp - 0.5f).sp)
                                }
                            }
                        }
                    }
                    d != null && prefs.lastTab == "bosses" -> {
                        val list = d.bosses.filter { q.isEmpty() || it.name.lowercase().contains(q) || it.tactics.lowercase().contains(q) }
                        if (list.isEmpty()) {
                            Text(stringResource(R.string.storm_walkthrough_empty), color = mutedColor, fontSize = 11.5.sp, modifier = Modifier.padding(14.dp))
                        } else {
                            list.forEach { b ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(Color.White.copy(alpha = 0.07f))
                                        .padding(9.dp),
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Text("${b.name}${if (b.stage.isNotBlank()) " [${b.stage}]" else ""}", color = txtColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    if (b.weakness.isNotBlank()) {
                                        Text("${stringResource(R.string.storm_walkthrough_weakness)}: ${b.weakness}", color = Color(0xFFFDE68A), fontSize = 11.sp)
                                    }
                                    if (b.tactics.isNotBlank()) {
                                        Text(b.tactics, color = mutedColor, fontSize = prefs.fontSizeSp.sp)
                                    }
                                }
                            }
                        }
                    }
                    d != null && prefs.lastTab == "secrets" -> {
                        val list = d.secrets.filter { q.isEmpty() || it.title.lowercase().contains(q) || it.location.lowercase().contains(q) }
                        if (list.isEmpty()) {
                            Text(stringResource(R.string.storm_walkthrough_empty), color = mutedColor, fontSize = 11.5.sp, modifier = Modifier.padding(14.dp))
                        } else {
                            val pct = (prefs.foundSecrets.size.toFloat() / d.secrets.size.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
                            LinearProgressIndicator(
                                progress = pct,
                                color = Color(0xFF34D399),
                                backgroundColor = Color.White.copy(alpha = 0.14f),
                                modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(99.dp)),
                            )
                            list.forEach { s ->
                                val found = prefs.foundSecrets.contains(s.id)
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(Color.White.copy(alpha = if (found) 0.04f else 0.07f))
                                        .padding(9.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Checkbox(
                                            checked = found,
                                            onCheckedChange = { checked ->
                                                val next = if (checked) prefs.foundSecrets + s.id else prefs.foundSecrets - s.id
                                                updatePrefs(prefs.copy(foundSecrets = next))
                                            },
                                            colors = CheckboxDefaults.colors(checkedColor = Color(0xFF34D399), uncheckedColor = mutedColor),
                                            modifier = Modifier.size(22.dp),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(s.title, color = txtColor, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                        if (s.difficulty.isNotBlank()) Text(s.difficulty, color = accent, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                                    }
                                    if (s.location.isNotBlank()) Text(s.location, color = mutedColor, fontSize = (prefs.fontSizeSp - 0.5f).sp)
                                    if (s.condition.isNotBlank()) Text(s.condition, color = mutedColor, fontSize = (prefs.fontSizeSp - 0.5f).sp)
                                    if (s.reward.isNotBlank()) Text(s.reward, color = Color(0xFF6EE7B7), fontSize = (prefs.fontSizeSp - 0.5f).sp)
                                }
                            }
                        }
                    }
                    d != null && prefs.lastTab == "codes" -> {
                        if (isRaHardcore) {
                            Text(
                                stringResource(R.string.storm_walkthrough_hc_blocked),
                                color = Color(0xFFFCA5A5),
                                fontSize = 11.sp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0x33EF4444))
                                    .padding(8.dp),
                            )
                        }
                        val list = d.codes.filter { q.isEmpty() || it.title.lowercase().contains(q) || it.code.lowercase().contains(q) }
                        if (list.isEmpty()) {
                            Text(stringResource(R.string.storm_walkthrough_empty), color = mutedColor, fontSize = 11.5.sp, modifier = Modifier.padding(14.dp))
                        } else {
                            list.forEach { c ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(Color.White.copy(alpha = 0.07f))
                                        .padding(9.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(c.title, color = txtColor, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                        if (c.type.isNotBlank()) Text(c.type, color = accent, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                                    }
                                    Text(
                                        text = c.code,
                                        color = Color(0xFF38BDF8),
                                        fontSize = 12.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(Color.Black.copy(alpha = 0.35f))
                                            .padding(6.dp),
                                    )
                                    if (c.effect.isNotBlank()) Text(c.effect, color = mutedColor, fontSize = (prefs.fontSizeSp - 0.5f).sp)
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            text = stringResource(R.string.storm_walkthrough_copy),
                                            color = txtColor,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(Color.White.copy(alpha = 0.14f))
                                                .clickable {
                                                    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                    cb?.setPrimaryClip(ClipData.newPlainText("cheat", c.code))
                                                    Toast.makeText(context, context.getString(R.string.storm_walkthrough_copied), Toast.LENGTH_SHORT).show()
                                                }
                                                .padding(horizontal = 9.dp, vertical = 4.dp),
                                        )
                                        if (onApplyCheat != null) {
                                            Text(
                                                text = stringResource(R.string.storm_walkthrough_apply),
                                                color = Color.White,
                                                fontSize = 10.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(if (isRaHardcore) Color.Gray else accent)
                                                    .clickable(enabled = !isRaHardcore) {
                                                        val ok = onApplyCheat(c.title, c.code)
                                                        val msgRes = if (ok) R.string.storm_walkthrough_applied else R.string.storm_walkthrough_hc_blocked
                                                        Toast.makeText(context, context.getString(msgRes), Toast.LENGTH_SHORT).show()
                                                    }
                                                    .padding(horizontal = 9.dp, vertical = 4.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    d != null && prefs.lastTab == "mods" -> {
                        if (d.retroachievementsUrl.isNotBlank()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(Color.White.copy(alpha = 0.07f))
                                    .padding(9.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("RetroAchievements", color = txtColor, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    stringResource(R.string.storm_walkthrough_open),
                                    color = accent,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clickable {
                                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(d.retroachievementsUrl))) }
                                    },
                                )
                            }
                        }
                        d.mods.filter { q.isEmpty() || it.title.lowercase().contains(q) }.forEach { m ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(Color.White.copy(alpha = 0.07f))
                                    .padding(9.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(m.title, color = txtColor, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                    if (m.url.isNotBlank()) {
                                        Text(
                                            stringResource(R.string.storm_walkthrough_open),
                                            color = accent,
                                            fontSize = 10.5.sp,
                                            modifier = Modifier.clickable {
                                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(m.url))) }
                                            },
                                        )
                                    }
                                }
                                if (m.description.isNotBlank()) Text(m.description, color = mutedColor, fontSize = (prefs.fontSizeSp - 0.5f).sp)
                            }
                        }
                        d.manuals.filter { q.isEmpty() || it.title.lowercase().contains(q) }.forEach { m ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(Color.White.copy(alpha = 0.07f))
                                    .padding(9.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(m.title, color = txtColor, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                    if (m.language.isNotBlank()) Text(m.language, color = mutedColor, fontSize = 10.sp)
                                }
                                if (m.url.isNotBlank()) {
                                    Text(
                                        stringResource(R.string.storm_walkthrough_open),
                                        color = accent,
                                        fontSize = 10.5.sp,
                                        modifier = Modifier.clickable {
                                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(m.url))) }
                                        },
                                    )
                                }
                            }
                        }
                        if (d.mods.isEmpty() && d.manuals.isEmpty() && d.retroachievementsUrl.isBlank()) {
                            Text(stringResource(R.string.storm_walkthrough_empty), color = mutedColor, fontSize = 11.5.sp, modifier = Modifier.padding(14.dp))
                        }
                    }

                    else -> {
                        Text(stringResource(R.string.storm_walkthrough_empty), color = mutedColor, fontSize = 11.5.sp, modifier = Modifier.padding(14.dp))
                    }
                }
    }
}

package com.lianwenqi.app.creativepersona.ui

import com.lianwenqi.app.ui.theme.overlayColor
import com.lianwenqi.app.ui.theme.surfaceElevation
import com.lianwenqi.app.ui.theme.uiBorder
import com.lianwenqi.app.ui.theme.uiBorderStroke
import com.lianwenqi.app.ui.components.revealOnIme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Balance
import androidx.compose.material.icons.outlined.TheaterComedy
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.ui.components.CenteredDialog
import com.lianwenqi.app.ui.components.dialogContentTouchShield
import com.lianwenqi.app.ui.screens.StyleSettingsPalette
import com.lianwenqi.app.ui.screens.rememberStyleSettingsPalette

/** Keep the entire feature on the same light/dark palette as the settings and style pages. */
@Composable
internal fun PersonaCard(
    modifier: Modifier = Modifier,
    palette: StyleSettingsPalette = rememberStyleSettingsPalette(),
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = palette.card,
        contentColor = palette.title,
        border = uiBorderStroke(1.dp, palette.border)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PersonaHeader(title: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    val palette = rememberStyleSettingsPalette()
    TopAppBar(
        title = { Text(title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
            }
        },
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = palette.page, scrolledContainerColor = palette.page,
            titleContentColor = palette.title, navigationIconContentColor = palette.title
        )
    )
}

internal enum class PersonaTab(val title: String) {
    Overview("总览"), Portrait("画像"), Psychology("深层心理"), Values("六价值")
}

@Composable
internal fun PersonaTabs(selected: PersonaTab, onSelect: (PersonaTab) -> Unit) {
    val palette = rememberStyleSettingsPalette()
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(12.dp)).background(palette.card)
            .uiBorder(1.dp, palette.border, RoundedCornerShape(12.dp))
            .selectableGroup().padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        PersonaTab.entries.forEach { tab ->
            val active = selected == tab
            Row(
                modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (active) palette.selectedTab else Color.Transparent)
                    .selectable(active, role = Role.Tab, onClick = { onSelect(tab) })
                    .testTag("persona-tab-${tab.name}").padding(horizontal = 1.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(tab.title, color = if (active) palette.accent else palette.secondary,
                    fontSize = 13.sp, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium)
            }
        }
    }
}

@Composable
internal fun PersonaIconTile(icon: ImageVector, modifier: Modifier = Modifier, destructive: Boolean = false) {
    val palette = rememberStyleSettingsPalette()
    val tint = if (destructive) MaterialTheme.colorScheme.error else palette.accent
    Box(modifier.size(44.dp).background(tint.copy(alpha = .09f), RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp), tint = tint)
    }
}

@Composable
internal fun PersonaSectionHeading(title: String, subtitle: String? = null, modifier: Modifier = Modifier) {
    val palette = rememberStyleSettingsPalette()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, color = palette.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        if (!subtitle.isNullOrBlank()) Text(subtitle, color = palette.secondary, fontSize = 12.sp, lineHeight = 19.sp)
    }
}

@Composable
internal fun PersonaHint(title: String, text: String) {
    PersonaCard { PersonaSectionHeading(title, text) }
}

@Composable
internal fun PersonaEmptyState(
    title: String, text: String, icon: ImageVector = Icons.Outlined.Description, modifier: Modifier = Modifier
) {
    val palette = rememberStyleSettingsPalette()
    PersonaCard(modifier) {
        Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PersonaIconTile(icon, Modifier.size(52.dp))
            Text(title, color = palette.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            Text(text, color = palette.secondary, fontSize = 13.sp, lineHeight = 21.sp, textAlign = TextAlign.Center)
        }
    }
}

@Composable
internal fun PersonaNotice(text: String, modifier: Modifier = Modifier, error: Boolean = false) {
    val palette = rememberStyleSettingsPalette()
    val tint = if (error) MaterialTheme.colorScheme.error else palette.accent
    Row(modifier.fillMaxWidth().background(tint.copy(alpha = .07f), RoundedCornerShape(10.dp)).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
        Icon(Icons.Outlined.Info, null, Modifier.padding(top = 2.dp).size(16.dp), tint = tint)
        Text(text, color = if (error) tint else palette.secondary, fontSize = 12.sp, lineHeight = 20.sp,
            modifier = Modifier.weight(1f))
    }
}

@Composable
internal fun PersonaStatusBadge(status: String) {
    val palette = rememberStyleSettingsPalette()
    val tint = when (status) {
        "FAILED", "REJECTED" -> MaterialTheme.colorScheme.error
        "CREATED", "PENDING", "CANCELLED" -> palette.secondary
        else -> palette.accent
    }
    Text(personaStatus(status), color = tint, fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.background(tint.copy(alpha = .09f), RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 4.dp))
}

@Composable
internal fun PersonaActionButton(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    icon: ImageVector? = null, secondary: Boolean = false, destructive: Boolean = false
) {
    val palette = rememberStyleSettingsPalette()
    val tint = if (destructive) MaterialTheme.colorScheme.error else palette.accent
    val content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
        if (icon != null) Icon(icon, null, Modifier.padding(end = 7.dp).size(17.dp))
        Text(text, fontSize = 13.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    }
    if (secondary) {
        OutlinedButton(onClick, modifier.heightIn(min = 48.dp), enabled = enabled, shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 11.dp),
            border = uiBorderStroke(1.dp, if (enabled) palette.border else palette.border.copy(alpha = .6f)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = if (destructive) tint else palette.title,
                disabledContentColor = palette.secondary.copy(alpha = .5f)), content = content)
    } else {
        Button(onClick, modifier.heightIn(min = 48.dp), enabled = enabled, shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 11.dp),
            colors = ButtonDefaults.buttonColors(containerColor = tint, contentColor = if (destructive) MaterialTheme.colorScheme.onError else palette.card,
                disabledContainerColor = palette.border, disabledContentColor = palette.secondary.copy(alpha = .6f)), content = content)
    }
}

@Composable
internal fun PersonaTextAction(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    icon: ImageVector? = null, destructive: Boolean = false
) {
    val palette = rememberStyleSettingsPalette()
    TextButton(onClick, modifier.heightIn(min = 44.dp), enabled = enabled, shape = RoundedCornerShape(8.dp),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
        colors = ButtonDefaults.textButtonColors(contentColor = if (destructive) MaterialTheme.colorScheme.error else palette.accent,
            disabledContentColor = palette.secondary.copy(alpha = .5f))) {
        if (icon != null) Icon(icon, null, Modifier.padding(end = 5.dp).size(16.dp))
        Text(text, fontSize = 12.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
    }
}

@Composable
internal fun PersonaTextField(
    value: String, onValueChange: (String) -> Unit, label: String, modifier: Modifier = Modifier,
    enabled: Boolean = true, singleLine: Boolean = true, minLines: Int = 1, maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE
) {
    val palette = rememberStyleSettingsPalette()
    OutlinedTextField(value, onValueChange, modifier.revealOnIme().fillMaxWidth(), enabled = enabled, singleLine = singleLine,
        minLines = minLines, maxLines = maxLines, label = { Text(label, fontSize = 13.sp) },
        shape = RoundedCornerShape(10.dp), textStyle = MaterialTheme.typography.bodyMedium.copy(color = palette.title, lineHeight = 23.sp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = palette.accent, unfocusedBorderColor = palette.border,
            focusedContainerColor = palette.card, unfocusedContainerColor = palette.page,
            disabledContainerColor = palette.page, focusedTextColor = palette.title, unfocusedTextColor = palette.title,
            disabledTextColor = palette.secondary, focusedLabelColor = palette.accent, unfocusedLabelColor = palette.secondary,
            cursorColor = palette.accent))
}

/** Fixed header and actions, with only the form scrolling when the keyboard reduces available space. */
@Composable
internal fun PersonaDialog(
    title: String, onDismiss: () -> Unit, subtitle: String? = null, icon: ImageVector = Icons.Default.AutoAwesome,
    busy: Boolean = false, confirmText: String? = null, confirmEnabled: Boolean = true, confirmTag: String? = null,
    onConfirm: () -> Unit = {}, dismissText: String? = "取消", destructive: Boolean = false,
    scrollContent: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    val palette = rememberStyleSettingsPalette()
    val dismiss = { if (!busy) onDismiss() }
    CenteredDialog(onDismissRequest = dismiss, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
        val compactHeader = maxHeight < 360.dp
        Surface(Modifier.widthIn(max = 560.dp).fillMaxWidth().heightIn(max = maxHeight).dialogContentTouchShield(),
            shape = RoundedCornerShape(20.dp), color = overlayColor(palette.card), contentColor = palette.title,
            border = uiBorderStroke(1.dp, palette.border), shadowElevation = surfaceElevation(12.dp)) {
            Column {
                PersonaDialogHeading(title, subtitle, icon, busy, destructive, dismiss, compact = compactHeader)
                HorizontalDivider(color = palette.border)
                Column(Modifier.weight(1f, fill = false).fillMaxWidth()
                    .then(if (scrollContent) Modifier.verticalScroll(rememberScrollState()) else Modifier).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp), content = content)
                if (confirmText != null || dismissText != null) {
                    HorizontalDivider(color = palette.border)
                    Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        if (dismissText != null) PersonaActionButton(dismissText, dismiss, Modifier.weight(1f), enabled = !busy, secondary = true)
                        if (confirmText != null) PersonaActionButton(
                            if (busy) "处理中…" else confirmText, onConfirm,
                            Modifier.weight(1f).then(if (confirmTag != null) Modifier.testTag(confirmTag) else Modifier),
                            enabled = !busy && confirmEnabled, destructive = destructive)
                    }
                }
            }
        }
    }
}

@Composable
internal fun PersonaReaderDialog(title: String, subtitle: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val palette = rememberStyleSettingsPalette()
    CenteredDialog(onDismissRequest = onDismiss, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        val compactHeader = maxHeight < 360.dp
        Surface(Modifier.widthIn(max = 760.dp).fillMaxWidth().height(maxHeight * .94f)
            .dialogContentTouchShield(), shape = RoundedCornerShape(20.dp), color = overlayColor(palette.card), contentColor = palette.title,
            border = uiBorderStroke(1.dp, palette.border), shadowElevation = surfaceElevation(12.dp)) {
            Column {
                PersonaDialogHeading(title, subtitle, Icons.Outlined.Description, false, false, onDismiss, compact = compactHeader)
                HorizontalDivider(color = palette.border)
                content()
            }
        }
    }
}

@Composable
private fun PersonaDialogHeading(
    title: String, subtitle: String?, icon: ImageVector, busy: Boolean, destructive: Boolean,
    onDismiss: () -> Unit, compact: Boolean = false
) {
    val palette = rememberStyleSettingsPalette()
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, top = if (compact) 6.dp else 16.dp, end = 10.dp, bottom = if (compact) 6.dp else 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (!compact) PersonaIconTile(icon, destructive = destructive)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = palette.title, fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold, maxLines = if (compact) 1 else 2, overflow = TextOverflow.Ellipsis)
            if (!compact && !subtitle.isNullOrBlank()) Text(subtitle, color = palette.secondary, fontSize = 11.sp, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        IconButton(onDismiss, enabled = !busy, modifier = Modifier.testTag("persona-dialog-close")) {
            Icon(Icons.Default.Close, "关闭", Modifier.size(20.dp), tint = if (busy) palette.border else palette.secondary)
        }
    }
}

@Composable
internal fun PersonaLoading(text: String, modifier: Modifier = Modifier) {
    val palette = rememberStyleSettingsPalette()
    Column(modifier.fillMaxWidth().padding(40.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        CircularProgressIndicator(Modifier.size(28.dp), color = palette.accent, strokeWidth = 2.dp)
        Text(text, color = palette.secondary, fontSize = 13.sp)
    }
}

@Composable
internal fun PersonaLabel(label: String, text: String) {
    val palette = rememberStyleSettingsPalette()
    if (text.isNotBlank()) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, color = palette.secondary, style = MaterialTheme.typography.labelMedium)
            Text(text, color = palette.title, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

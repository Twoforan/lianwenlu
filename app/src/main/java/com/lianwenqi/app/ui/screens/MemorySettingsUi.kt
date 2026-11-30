package com.lianwenqi.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal data class MemorySettingsPalette(
    val page: Color,
    val card: Color,
    val title: Color,
    val muted: Color,
    val accent: Color,
    val accentSoft: Color,
    val border: Color,
    val field: Color
)

internal fun memorySettingsPalette(nightMode: Boolean) = MemorySettingsPalette(
    page = settingsPageBackground(nightMode),
    card = if (nightMode) Color(0xFF201F28) else Color.White,
    title = if (nightMode) Color(0xFFF2EFF7) else Color(0xFF202133),
    muted = if (nightMode) Color(0xFFA6A1B3) else Color(0xFF70798C),
    accent = if (nightMode) Color(0xFF9F94FF) else Color(0xFF6658E8),
    accentSoft = if (nightMode) Color(0xFF302A4D) else Color(0xFFF0EFFF),
    border = if (nightMode) Color(0xFF34313F) else Color(0xFFE8EAF0),
    field = if (nightMode) Color(0xFF191820) else Color(0xFFFAFAFC)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MemorySettingsPage(
    title: String,
    palette: MemorySettingsPalette,
    onBack: () -> Unit,
    onHelp: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Scaffold(
        containerColor = palette.page,
        topBar = {
            TopAppBar(
                title = {
                    Text(title, color = palette.title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = palette.title)
                    }
                },
                actions = {
                    if (onHelp != null) {
                        IconButton(onClick = onHelp) {
                            Icon(Icons.Outlined.HelpOutline, "向量化说明", tint = palette.muted, modifier = Modifier.size(21.dp))
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = palette.page,
                    scrolledContainerColor = palette.page
                )
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content = content
        )
    }
}

@Composable
internal fun MemorySectionTitle(title: String, description: String, palette: MemorySettingsPalette) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, color = palette.title, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
        Text(description, color = palette.muted, fontSize = 11.sp, lineHeight = 17.sp)
    }
}

@Composable
internal fun MemorySettingsCard(palette: MemorySettingsPalette, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(3.dp, shape)
            .clip(shape)
            .background(palette.card)
            .border(1.dp, palette.border, shape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content
    )
}

@Composable
internal fun MemoryToolHeader(
    title: String,
    description: String,
    icon: ImageVector,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    palette: MemorySettingsPalette
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(palette.accentSoft),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = palette.accent, modifier = Modifier.size(19.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = palette.title, fontSize = 13.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold)
            Text(description, color = palette.muted, fontSize = 11.sp, lineHeight = 16.sp)
        }
        MemorySwitch(checked, onCheckedChange, palette, title)
    }
}

@Composable
internal fun MemorySwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    palette: MemorySettingsPalette,
    label: String
) {
    SettingsSwitch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        label = label,
        checkedTrackColor = palette.accent
    )
}

@Composable
internal fun MemoryToggleRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    palette: MemorySettingsPalette
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(title, color = palette.title, fontSize = 13.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium)
            Text(description, color = palette.muted, fontSize = 11.sp, lineHeight = 17.sp)
        }
        MemorySwitch(checked, onCheckedChange, palette, title)
    }
}

@Composable
internal fun MemoryDivider(palette: MemorySettingsPalette) {
    HorizontalDivider(color = palette.border)
}

@Composable
internal fun MemorySelectionRow(
    label: String,
    value: String,
    palette: MemorySettingsPalette,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(palette.field)
            .border(1.dp, palette.border, RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, color = palette.muted, fontSize = 11.sp, lineHeight = 16.sp)
            Text(value, color = palette.title, fontSize = 13.sp, lineHeight = 19.sp)
        }
        Spacer(Modifier.width(8.dp))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = palette.muted, modifier = Modifier.size(20.dp))
    }
}

@Composable
internal fun MemoryNavigationRow(
    title: String,
    description: String,
    icon: ImageVector,
    palette: MemorySettingsPalette,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(palette.accentSoft), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = palette.accent, modifier = Modifier.size(19.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, color = palette.title, fontSize = 13.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium)
            Text(description, color = palette.muted, fontSize = 11.sp, lineHeight = 17.sp)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = palette.muted, modifier = Modifier.size(20.dp))
    }
}

@Composable
internal fun MemoryStatusLabel(text: String, palette: MemorySettingsPalette) {
    Text(
        text,
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(palette.accentSoft).padding(horizontal = 9.dp, vertical = 5.dp),
        color = palette.accent,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium
    )
}

@Composable
internal fun memoryTextFieldColors(palette: MemorySettingsPalette) = OutlinedTextFieldDefaults.colors(
    focusedTextColor = palette.title,
    unfocusedTextColor = palette.title,
    focusedContainerColor = palette.field,
    unfocusedContainerColor = palette.field,
    focusedBorderColor = palette.accent,
    unfocusedBorderColor = palette.border,
    focusedLabelColor = palette.accent,
    unfocusedLabelColor = palette.muted,
    cursorColor = palette.accent
)

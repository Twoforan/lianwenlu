package com.lianwenqi.app.creativepersona.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lianwenqi.app.ui.screens.StyleSettingsPalette
import com.lianwenqi.app.ui.screens.rememberStyleSettingsPalette

/** Shared with the style/settings pages so light and dark appearances stay consistent. */
@Composable
internal fun PersonaCard(
    modifier: Modifier = Modifier,
    palette: StyleSettingsPalette = rememberStyleSettingsPalette(),
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = palette.card,
        contentColor = palette.title,
        border = BorderStroke(1.dp, palette.border),
        shadowElevation = 2.dp
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PersonaHeader(title: String, onBack: () -> Unit) {
    val palette = rememberStyleSettingsPalette()
    TopAppBar(
        title = { Text(title, fontWeight = FontWeight.SemiBold) },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = palette.page,
            titleContentColor = palette.title,
            navigationIconContentColor = palette.title
        )
    )
}

internal enum class PersonaTab(val title: String) {
    Overview("人格"), Work("作品"), History("历史")
}

@Composable
internal fun PersonaTabs(selected: PersonaTab, onSelect: (PersonaTab) -> Unit) {
    val palette = rememberStyleSettingsPalette()
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(10.dp)).background(palette.card)
            .horizontalScroll(rememberScrollState()).selectableGroup().padding(5.dp),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        PersonaTab.entries.forEach { tab ->
            val active = selected == tab
            Text(
                tab.title,
                modifier = Modifier.clip(RoundedCornerShape(8.dp))
                    .background(if (active) palette.selectedTab else palette.card)
                    .selectable(active, role = Role.Tab, onClick = { onSelect(tab) })
                    .testTag("persona-tab-${tab.name}").padding(horizontal = 18.dp, vertical = 10.dp),
                color = if (active) palette.accent else palette.secondary,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
            )
        }
    }
}

@Composable
internal fun PersonaHint(title: String, text: String) {
    val palette = rememberStyleSettingsPalette()
    PersonaCard {
        Text(title, fontWeight = FontWeight.SemiBold)
        Text(text, color = palette.secondary, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
internal fun PersonaLabel(label: String, text: String) {
    val palette = rememberStyleSettingsPalette()
    if (text.isNotBlank()) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(label, color = palette.secondary, style = MaterialTheme.typography.labelMedium)
            Text(text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

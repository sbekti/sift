package com.bekti.sift.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.bekti.sift.R
import com.bekti.sift.ui.components.TooltipIconButton
import kotlin.math.roundToInt

/** A settings page that scrolls. The back arrow shows when the page fills the window. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsPage(title: String, onBack: (() -> Unit)?, content: @Composable ColumnScope.() -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    onBack?.let { TooltipIconButton(R.drawable.ic_arrow_back, stringResource(R.string.back), it) }
                }
            )
        }
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(padding)
                .padding(bottom = 16.dp),
            content = content
        )
    }
}

@Composable
internal fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp)
    )
}

/** A paragraph that explains the settings around it. */
@Composable
internal fun HelpText(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp)
    )
}

/** A setting that is on or off. The whole row toggles it. */
@Composable
internal fun SwitchRow(title: String, summary: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        supportingContent = summary?.let { { Text(it) } },
        trailingContent = { Switch(checked = checked, onCheckedChange = null) },
        // Clear, so the row also sits on a dialog's surface.
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
    ) {
        Text(title)
    }
}

/** A slider over [choices] with the current one written beside it. Letting go calls [onChange]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChoiceSlider(
    choices: List<Int>,
    selected: Int,
    label: @Composable (Int) -> String,
    onChange: (Int) -> Unit
) {
    val state = remember(selected) {
        val index = choices.indexOf(selected).coerceAtLeast(0)
        SliderState(index.toFloat(), choices.size - 2, 0f..choices.lastIndex.toFloat())
    }
    val choice = choices[state.value.roundToInt()]
    val text = label(choice)
    Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Slider(
            state = state,
            onValueChange = { state.value = it },
            onValueChangeFinished = { onChange(choice) },
            // Read out as the value it stands for, not as a position.
            modifier = Modifier.weight(1f).semantics { stateDescription = text }
        )
        // A fixed width, so the slider keeps its length as the value changes.
        Text(text, maxLines = 1, modifier = Modifier.width(120.dp).padding(start = 16.dp))
    }
}

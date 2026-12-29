package io.github.professorengineergit.tentako.widget

import io.github.professorengineergit.tentako.ui.oneLine
import io.github.professorengineergit.tentako.core.Hosts
import android.content.Context
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.GitHubLinks
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.WinterEffect
import io.github.professorengineergit.tentako.ui.IceLevelsDark
import io.github.professorengineergit.tentako.ui.IceLevelsLight
import java.text.NumberFormat
import java.time.LocalDate

@Composable
internal fun LoginRow(login: String, entry: CalendarEntry?, canRemove: Boolean, onRemove: () -> Unit) {
    val name = when {
        login != GraphConfig.ME -> "@$login"
        entry?.login != null -> stringResource(R.string.widget_config_me, entry.login)
        else -> stringResource(R.string.widget_you)
    }
    val status = when {
        entry == null -> stringResource(R.string.widget_loading)
        entry.problem == GraphProblem.NOT_FOUND -> stringResource(R.string.widget_user_not_found, login)
        entry.problem == GraphProblem.SIGN_IN -> stringResource(R.string.widget_sign_in)
        !entry.hasData -> stringResource(R.string.widget_waiting)
        else -> pluralStringResource(R.plurals.widget_total_year, entry.total, NumberFormat.getIntegerInstance().format(entry.total))
    }
    val problem = entry?.problem == GraphProblem.NOT_FOUND
    ListItem(
        headlineContent = { Text(name) },
        supportingContent = { Text(status, color = if (problem) MaterialTheme.colorScheme.error else Color.Unspecified) },
        trailingContent = if (canRemove) {
            { IconButton(onClick = onRemove) { Icon(Icons.Default.Close, stringResource(R.string.widget_config_remove, name)) } }
        } else null,
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}

@Composable
internal fun AddLogin(logins: List<String>, text: String, onText: (String) -> Unit, onAdd: (String) -> Unit) {
    val login = text.trim().removePrefix("@").removePrefix("${Hosts.web}/").trimEnd('/')
    val valid = GitHubLinks.isLogin(login)
    val duplicate = logins.any { it.equals(login, ignoreCase = true) }
    val error = when {
        login.isEmpty() -> null
        !valid -> stringResource(R.string.widget_config_invalid)
        duplicate -> stringResource(R.string.widget_config_duplicate)
        else -> null
    }
    fun add() {
        if (valid && !duplicate) {
            onAdd(login)
            onText("")
        }
    }
    Column(Modifier.padding(horizontal = 16.dp)) {
        FieldWithButton({ modifier ->
            OutlinedTextField(
                value = text,
                onValueChange = { onText(it.oneLine()) },
                label = { Text(stringResource(R.string.widget_config_add_person)) },
                placeholder = { Text(stringResource(R.string.widget_config_login_hint)) },
                singleLine = true,
                isError = error != null,
                supportingText = error?.let { { Text(it) } },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { add() }),
                modifier = modifier,
            )
        }) {
            IconButton(onClick = ::add, enabled = valid && !duplicate) {
                Icon(Icons.Default.Add, stringResource(R.string.widget_config_add_person))
            }
        }
        if (GraphConfig.ME !in logins) {
            TextButton(onClick = { onAdd(GraphConfig.ME) }) { Text(stringResource(R.string.widget_config_add_me)) }
        }
    }
}

@Composable
internal fun colorName(option: GraphColors): String = stringResource(
    when (option) {
        GraphColors.GITHUB -> R.string.widget_colors_github
        GraphColors.DYNAMIC -> R.string.widget_colors_dynamic
        GraphColors.MONOCHROME -> R.string.widget_colors_mono
    },
)

/** shows a few squares in its colours so you see the difference before picking */
@Composable
internal fun ColorChoice(option: GraphColors, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val swatch = swatch(LocalContext.current, option, isSystemInDarkTheme(), MaterialTheme.colorScheme.onSurface)
    val border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    Surface(
        onClick = onClick, selected = selected, modifier = modifier, shape = RoundedCornerShape(16.dp), border = border,
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
    ) {
        Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                swatch.forEach { Box(Modifier.size(12.dp).clip(RoundedCornerShape(3.dp)).background(it)) }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                colorName(option),
                style = MaterialTheme.typography.labelMedium, maxLines = 2,
            )
        }
    }
}

private fun swatch(context: Context, option: GraphColors, dark: Boolean, onSurface: Color): List<Color> = when (option) {
    GraphColors.GITHUB -> if (WinterEffect.GRAPH in AppGraph.settings.value.winter.on(LocalDate.now()).effects) (if (dark) IceLevelsDark else IceLevelsLight).map(::Color) else if (dark) listOf(0xFF151B23, 0xFF033A16, 0xFF196C2E, 0xFF2EA043, 0xFF56D364).map(::Color)
    else listOf(0xFFEFF2F5, 0xFFACEEBB, 0xFF4AC26B, 0xFF2DA44E, 0xFF116329).map(::Color)
    GraphColors.DYNAMIC -> {
        val primary = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (dark) dynamicDarkColorScheme(context).primary else dynamicLightColorScheme(context).primary
        } else if (dark) Color(0xFF4493F8) else Color(0xFF0969DA)
        listOf(onSurface.copy(alpha = 0.1f)) + listOf(0.3f, 0.5f, 0.75f, 1f).map { primary.copy(alpha = it) }
    }
    GraphColors.MONOCHROME -> listOf(0.1f, 0.3f, 0.5f, 0.72f, 1f).map { onSurface.copy(alpha = it) }
}


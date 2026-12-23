package io.github.professorengineergit.tentako.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import java.util.Locale

/** the letter in place of a picture. As big as its circle allows, whatever the font size of the phone */
@Composable
fun Initial(login: String, size: Dp) {
    val font = with(LocalDensity.current) { (size * 0.44f).toSp() }
    Text(
        login.take(1).uppercase(Locale.ROOT), color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold,
        style = MaterialTheme.typography.labelLarge.copy(fontSize = font, lineHeight = font), softWrap = false,
    )
}

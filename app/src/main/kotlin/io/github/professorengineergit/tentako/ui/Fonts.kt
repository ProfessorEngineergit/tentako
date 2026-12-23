package io.github.professorengineergit.tentako.ui

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import io.github.professorengineergit.tentako.R

/** for code. some phones list a monospace font they don't ship and fall back to a proportional one */
val CodeFont = FontFamily(Font(R.font.jetbrains_mono), Font(R.font.jetbrains_mono_bold, FontWeight.Bold))

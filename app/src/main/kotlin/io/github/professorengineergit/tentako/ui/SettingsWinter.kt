package io.github.professorengineergit.tentako.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.MotionLevel
import io.github.professorengineergit.tentako.data.SnowAmount
import io.github.professorengineergit.tentako.data.Winter
import io.github.professorengineergit.tentako.data.WinterEffect
import io.github.professorengineergit.tentako.data.WinterMode
import io.github.professorengineergit.tentako.data.WinterSeason
import java.time.LocalDate
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

@StringRes
internal fun WinterMode.title(): Int = when (this) {
    WinterMode.OFF -> R.string.winter_off
    WinterMode.NORMAL -> R.string.winter_normal
    WinterMode.LOTS -> R.string.winter_lots
    WinterMode.ULTRA -> R.string.winter_ultra
}

@StringRes
internal fun WinterEffect.title(): Int = when (this) {
    WinterEffect.PULL -> R.string.winter_pull
    WinterEffect.LOADING -> R.string.winter_loading
    WinterEffect.INBOX -> R.string.winter_inbox
    WinterEffect.BUTTONS -> R.string.winter_buttons
    WinterEffect.SWIPES -> R.string.winter_swipes
    WinterEffect.MERGE -> R.string.winter_merge
    WinterEffect.TOUCH -> R.string.winter_touch
    WinterEffect.AIR -> R.string.winter_air
    WinterEffect.FROST -> R.string.winter_frost
    WinterEffect.DRIFT -> R.string.winter_drift
    WinterEffect.TILT -> R.string.winter_tilt
    WinterEffect.GRAPH -> R.string.winter_graph
    WinterEffect.WIDGETS -> R.string.winter_widgets
}

@StringRes
internal fun WinterEffect.summary(): Int = when (this) {
    WinterEffect.PULL -> R.string.winter_pull_text
    WinterEffect.LOADING -> R.string.winter_loading_text
    WinterEffect.INBOX -> R.string.winter_inbox_text
    WinterEffect.BUTTONS -> R.string.winter_buttons_text
    WinterEffect.SWIPES -> R.string.winter_swipes_text
    WinterEffect.MERGE -> R.string.winter_merge_text
    WinterEffect.TOUCH -> R.string.winter_touch_text
    WinterEffect.AIR -> R.string.winter_air_text
    WinterEffect.FROST -> R.string.winter_frost_text
    WinterEffect.DRIFT -> R.string.winter_drift_text
    WinterEffect.TILT -> R.string.winter_tilt_text
    WinterEffect.GRAPH -> R.string.winter_graph_text
    WinterEffect.WIDGETS -> R.string.winter_widgets_text
}

private val USING = listOf(WinterEffect.PULL, WinterEffect.LOADING, WinterEffect.INBOX, WinterEffect.MERGE, WinterEffect.SWIPES, WinterEffect.BUTTONS, WinterEffect.TOUCH)
private val AROUND = listOf(WinterEffect.AIR, WinterEffect.FROST, WinterEffect.DRIFT, WinterEffect.TILT)
private val BEYOND = listOf(WinterEffect.GRAPH, WinterEffect.WIDGETS)

@Composable
internal fun WinterPage(main: MainViewModel) {
    val settings by AppGraph.settings.state.collectAsStateWithLifecycle()
    val winter = settings.winter
    fun set(change: (Winter) -> Winter) = AppGraph.settings.update { it.copy(winter = change(it.winter)) }

    WinterScene(winter, Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp).fillMaxWidth().height(208.dp).clip(RoundedCornerShape(groupCorner(settings.corners))))
    if (LocalSettings.current.motion == MotionLevel.OFF) SettingsNote(stringResource(R.string.winter_motion_off))
    val moves = LocalSettings.current.motion != MotionLevel.OFF
    SettingsGroup {
        if (moves) row("winterFilm") {
            NavRow(stringResource(R.string.winter_film), stringResource(R.string.winter_film_text)) { Onboarding.playFilm() }
        }
        row("winterMode") {
            SegmentRow(
                stringResource(R.string.winter_mode), stringResource(if (winter.mode == null) R.string.winter_mode_own else R.string.winter_mode_summary),
                winter.mode, WinterMode.entries, { stringResource((it ?: WinterMode.OFF).title()) },
            ) { mode -> if (mode != null) set { it.with(mode) } }
        }
        row("winterAmount") {
            SegmentRow(stringResource(R.string.winter_amount), null, winter.amount, SnowAmount.entries, {
                stringResource(when (it) { SnowAmount.LIGHT -> R.string.winter_amount_light; SnowAmount.MEDIUM -> R.string.winter_amount_medium; SnowAmount.HEAVY -> R.string.winter_amount_heavy })
            }) { v -> set { it.copy(amount = v) } }
        }
        row("winterSeason") {
            val now = winter.season.covers(LocalDate.now())
            SegmentRow(stringResource(R.string.winter_season), if (now) null else stringResource(R.string.winter_season_waiting), winter.season, WinterSeason.entries, {
                stringResource(when (it) { WinterSeason.NORTH -> R.string.winter_season_north; WinterSeason.SOUTH -> R.string.winter_season_south; WinterSeason.ALWAYS -> R.string.winter_season_always })
            }) { v -> set { it.copy(season = v) } }
        }
    }
    for ((title, effects) in listOf(R.string.winter_header_using to USING, R.string.winter_header_around to AROUND, R.string.winter_header_beyond to BEYOND)) {
        SettingsGroup(title = stringResource(title)) {
            effects.forEach { effect ->
                row("winter_${effect.name}") {
                    ToggleRow(stringResource(effect.title()), stringResource(effect.summary()), effect in winter.effects) { on -> set { it.with(effect, on) } }
                }
            }
        }
    }
    SettingsGroup(title = stringResource(R.string.winter_header_new_year)) {
        row("winterNewYear") {
            ToggleRow(stringResource(R.string.winter_new_year), stringResource(R.string.winter_new_year_summary), winter.newYear) { v -> set { it.copy(newYear = v) } }
        }
        if (moves) row("winterNewYearWatch") {
            NavRow(stringResource(R.string.winter_new_year_watch), stringResource(R.string.winter_new_year_watch_text)) { NewYearShow.preview(flight = false) }
        }
        if (moves) row("winterNewYearFlight") {
            NavRow(stringResource(R.string.winter_new_year_flight), stringResource(R.string.winter_new_year_flight_text)) { NewYearShow.preview(flight = true) }
        }
        row("winterRecap") {
            NavRow(stringResource(R.string.recap_channel), stringResource(R.string.recap_card_text)) { main.navigate(Route.Screen("people", listOf("recap"))) }
        }
    }
}

/** a night in the snow that shows the switches as they are set, whatever month it is */
@Composable
internal fun WinterScene(winter: Winter, modifier: Modifier = Modifier) {
    val clock = rememberSnowClock()
    val powder = remember { PowderState() }
    val on = winter.effects
    val stars = remember { Random(5).let { r -> List(46) { Triple(r.nextFloat(), r.nextFloat() * 0.62f, r.nextFloat()) } } }
    val path = remember { Path() }
    val white = Color(0xFFF1F7FF)
    Box(modifier.then(if (WinterEffect.TOUCH in on) Modifier.powder(powder) else Modifier)) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Brush.verticalGradient(listOf(Color(0xFF070C1F), Color(0xFF142550), Color(0xFF2C4C86))))
            val tint = ColorFilter.tint(white)
            stars.forEach { (x, y, s) -> sprite(SnowArt.soft, Offset(x * size.width, y * size.height), (1.6f + 2f * s).dp.toPx(), tint, 0.35f + 0.3f * s + 0.25f * sin(clock.time * (0.6f + s) + s * 40f)) }
            drawPath(drift(size.height, size.height * 0.42f, 0.6f, path), Brush.verticalGradient(listOf(Color(0xFF6E8FC4), Color(0xFF3C5A94)), size.height * 0.58f, size.height))
            drawPath(drift(size.height, size.height * 0.3f, 2.9f, path), Brush.verticalGradient(listOf(Color(0xFFDCEAFB), Color(0xFF8FAFDC)), size.height * 0.7f, size.height))
        }
        Icon(TentakoMark, null, Modifier.align(Alignment.BottomCenter).offset(y = (-30).dp).size(76.dp), tint = Color.White)
        Canvas(Modifier.fillMaxSize()) {
            drawPath(drift(size.height, size.height * 0.2f, 5.1f, path), Brush.verticalGradient(listOf(Color.White, Color(0xFFB7CFEE)), size.height * 0.8f, size.height))
            if (on.any { it != WinterEffect.GRAPH && it != WinterEffect.BUTTONS }) snow(clock.time, (70 * winter.amount.factor).roundToInt(), white, drift = clock.drift)
        }
        if (WinterEffect.FROST in on) Frost(Modifier.matchParentSize(), color = white)
        if (WinterEffect.TOUCH in on) PowderLayer(powder, Modifier.matchParentSize())
    }
}

package com.daybook.app.ui.workout

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daybook.app.data.WorkoutRepository
import com.daybook.app.data.ExerciseHowTo
import com.daybook.app.data.ai.AiProviderChoice
import com.daybook.app.data.ai.AiProviderRegistry
import com.daybook.app.data.ai.AiRequestObserver
import com.daybook.app.data.ai.AiResult
import com.daybook.app.data.ai.routine.RoutineAiAccess
import com.daybook.app.data.workout.EquipmentLabels
import com.daybook.app.data.workout.MuscleGroupLabels
import com.daybook.app.ui.theme.DaybookText
import com.daybook.app.ui.workout.beast.BeastCard
import com.daybook.app.ui.workout.beast.LocalBeastSurface
import com.daybook.app.util.safeLaunch
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject

/** Cleans an AI reply into one step per line: no markdown, numbering or bullets; bounded. */
internal fun parseHowToReply(raw: String): String? =
    raw.lines()
        .map { it.trim().replace(Regex("^(?:[-*•]+|\\d+[.)])\\s*"), "").replace("**", "").trim() }
        .filter { it.isNotEmpty() }
        .take(8)
        .joinToString("\n") { it.take(240) }
        .takeIf { it.isNotBlank() }

data class HowToUiState(
    val loaded: Boolean = false,
    val howTo: ExerciseHowTo? = null,
    val generating: Boolean = false,
    val canGenerate: Boolean = false,
    val error: String? = null
)

@HiltViewModel
class ExerciseHowToViewModel @Inject constructor(
    private val repo: WorkoutRepository,
    private val access: RoutineAiAccess,
    private val choice: AiProviderChoice
) : ViewModel() {
    private val _state = MutableStateFlow(HowToUiState())
    val state = _state.asStateFlow()
    private val observer = AiRequestObserver()

    fun load(exerciseId: String) {
        _state.value = HowToUiState(canGenerate = access.credentials(preferred()) != null)
        safeLaunch {
            val h = runCatching { repo.howToFor(exerciseId) }.getOrNull()
            _state.update { it.copy(loaded = true, howTo = h, canGenerate = access.credentials(preferred()) != null) }
        }
    }

    private fun preferred() = choice.resolve(AiProviderChoice.FEATURE_ROUTINE_BUILDER, access.states.value)

    fun generate(exerciseId: String) {
        if (_state.value.generating) return
        val creds = access.credentials(preferred()) ?: return
        access.acknowledge()
        _state.update { it.copy(generating = true, error = null) }
        safeLaunch(onError = { _state.update { s -> s.copy(generating = false, error = "Couldn't generate a how-to. Try again.") } }) {
            val ex = repo.resolveExercise(exerciseId)
            if (ex == null) { _state.update { it.copy(generating = false, error = "Exercise not found.") }; return@safeLaunch }
            observer.begin(creds.provider.label)
            val prompt = buildString {
                appendLine("Write concise how-to instructions for the gym exercise \"${ex.name}\".")
                appendLine("Primary muscle: ${MuscleGroupLabels[ex.primaryMuscle].orEmpty()}. Equipment: ${EquipmentLabels[ex.equipment].orEmpty()}.")
                appendLine("Reply with 3 to 6 short steps, one per line, plain text only: no numbering, bullets, markdown, title or extra commentary.")
            }
            val r = observer.wrap(AiProviderRegistry.forId(creds.provider)).complete(creds.apiKey, creds.model, prompt)
            observer.finish()
            when (r) {
                is AiResult.Failure -> _state.update { it.copy(generating = false, error = r.message) }
                is AiResult.Success -> {
                    val text = parseHowToReply(r.text)
                    if (text == null) {
                        _state.update { it.copy(generating = false, error = "The AI reply was empty. Try again.") }
                    } else {
                        repo.saveHowTo(exerciseId, text)
                        _state.update { it.copy(generating = false, howTo = repo.howToFor(exerciseId)) }
                    }
                }
            }
        }
    }
}

/** The sheet's "How to" block: steps + tips when data exists, otherwise an empty state with a
 *  "Generate how-to with AI" action. Never renders an empty card. */
@Composable
fun ExerciseHowToSection(exerciseId: String, viewModel: ExerciseHowToViewModel = hiltViewModel()) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(exerciseId) { viewModel.load(exerciseId) }
    if (!s.loaded) return
    val surf = LocalBeastSurface.current
    val h = s.howTo
    BeastCard(tint = com.daybook.app.ui.workout.beast.BeastTints.Neutral, modifier = Modifier.fillMaxWidth(), contentPadding = 14.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("How to", style = DaybookText.CardTitle, color = surf.text)
            if (h != null) {
                h.steps.forEachIndexed { i, step ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("${i + 1}.", style = DaybookText.CardSubtitle, color = surf.text)
                        Text(step, style = DaybookText.CardSubtitle, color = surf.text)
                    }
                }
                if (h.tips.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text("Tips", style = DaybookText.CardTitle, color = surf.text)
                    h.tips.forEach { Text("• $it", style = DaybookText.CardSubtitle, color = surf.text) }
                }
            } else {
                Text(
                    if (s.canGenerate) "No how-to for this exercise yet."
                    else "No how-to for this exercise yet. Write one when you edit it, or add an AI key in Settings to generate one.",
                    style = DaybookText.CardSubtitle, color = surf.text
                )
                if (s.canGenerate) {
                    Text("Sends only the exercise name, muscle and equipment to your AI provider.", style = DaybookText.Caption, color = surf.text)
                    BeastActionButton(
                        text = if (s.generating) "Generating..." else "Generate how-to with AI",
                        onClick = { viewModel.generate(exerciseId) },
                        enabled = !s.generating, loading = s.generating,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                s.error?.let { Text(it, style = DaybookText.Caption, color = com.daybook.app.ui.theme.DaybookColors.Danger) }
            }
        }
    }
    Spacer(Modifier.height(8.dp))
}

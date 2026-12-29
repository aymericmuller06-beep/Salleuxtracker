package com.example.salleuxtracker.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.example.salleuxtracker.data.Exercise
import com.example.salleuxtracker.ui.theme.Accent
import com.example.salleuxtracker.ui.theme.PrimaryDark

private val shape = RoundedCornerShape(26.dp)

/** Enveloppe les exercices enchaînés d'un superset. [footer] : ce qui vaut pour tous, comme le repos. */
@Composable
fun SupersetCard(menu: List<Pair<String, () -> Unit>> = emptyList(), footer: @Composable () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxWidth().clip(shape).background(PrimaryDark.copy(alpha = .45f)).border(1.5.dp, Accent.copy(alpha = .6f), shape).padding(8.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
) {
    Row(Modifier.fillMaxWidth().padding(start = 10.dp, top = if (menu.isEmpty()) 6.dp else 0.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Superset", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Accent)
        if (menu.isNotEmpty()) MenuButton("Options du superset", menu)
    }
    content()
    footer()
}

/** Choix de l'exercice à enchaîner. */
@Composable
fun <T> PartnerDialog(options: List<Pair<T, Exercise>>, onDismiss: () -> Unit, onPick: (T) -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("En superset avec…") },
    text = {
        if (options.isEmpty()) Text("Ajoute d'abord un autre exercice, puis reviens les lier.")
        else Column(Modifier.verticalScroll(rememberScrollState())) {
            options.forEach { (value, exercise) ->
                Row(
                    Modifier.fillMaxWidth().clickable { onDismiss(); onPick(value) }.padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    ExerciseThumb(exercise, size = 44.dp)
                    Text(exercise.name, style = MaterialTheme.typography.titleSmall)
                }
            }
        }
    },
    confirmButton = {},
    dismissButton = { TextButton(onDismiss) { Text("Annuler") } },
)

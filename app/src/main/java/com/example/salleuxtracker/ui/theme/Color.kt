package com.example.salleuxtracker.ui.theme

import androidx.annotation.ColorRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import com.example.salleuxtracker.R
import com.example.salleuxtracker.data.CARDIO
import com.example.salleuxtracker.data.Exercise
import com.example.salleuxtracker.data.STRETCH
import com.example.salleuxtracker.data.WARM_UP

// Les valeurs sont dans res/values/colors.xml, seul endroit que l'icône et l'écran de lancement savent lire aussi.

val Background: Color @Composable @ReadOnlyComposable get() = colorResource(R.color.background)
val CardColor: Color @Composable @ReadOnlyComposable get() = colorResource(R.color.card)
val FieldColor: Color @Composable @ReadOnlyComposable get() = colorResource(R.color.field)

/** Fonds de boutons et de cartes mises en avant ; textes en [OnPrimary]. */
val Primary: Color @Composable @ReadOnlyComposable get() = colorResource(R.color.primary)
val PrimaryDeep: Color @Composable @ReadOnlyComposable get() = colorResource(R.color.primary_deep)
val PrimaryDark: Color @Composable @ReadOnlyComposable get() = colorResource(R.color.primary_dark)
val OnPrimary: Color @Composable @ReadOnlyComposable get() = colorResource(R.color.on_primary)

/** Textes et chiffres d'accent sur fond sombre ; [OnAccent] s'écrit dessus. */
val Accent: Color @Composable @ReadOnlyComposable get() = colorResource(R.color.accent)
val OnAccent: Color @Composable @ReadOnlyComposable get() = colorResource(R.color.on_accent)
val Gold: Color @Composable @ReadOnlyComposable get() = colorResource(R.color.gold)

/** Jaune franc, réservé aux records. */
val RecordColor: Color @Composable @ReadOnlyComposable get() = colorResource(R.color.record)

/** Teinte des vignettes ; le nom du muscle est toujours écrit à côté. */
@Composable
@ReadOnlyComposable
fun exerciseColor(exercise: Exercise): Color = colorResource(groupRes(exercise))

@ColorRes
private fun groupRes(exercise: Exercise) = if (exercise.name == WARM_UP) R.color.group_warm_up else when (exercise.muscle) {
    "Pectoraux", "Épaules" -> R.color.group_chest
    "Dos" -> R.color.group_back
    "Biceps", "Triceps", "Avant-bras" -> R.color.group_arms
    "Quadriceps", "Ischios", "Fessiers", "Adducteurs", "Mollets" -> R.color.group_legs
    "Abdos" -> R.color.group_abs
    CARDIO -> R.color.group_cardio
    STRETCH -> R.color.group_warm_up
    else -> R.color.primary
}

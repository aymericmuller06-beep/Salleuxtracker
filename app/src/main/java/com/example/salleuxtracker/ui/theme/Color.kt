package com.example.salleuxtracker.ui.theme

import androidx.annotation.ColorRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import com.example.salleuxtracker.R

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

/** Teinte des vignettes ; le nom du muscle est toujours écrit à côté. */
@Composable
@ReadOnlyComposable
fun muscleColor(muscle: String): Color = colorResource(muscleRes(muscle))

@ColorRes
private fun muscleRes(muscle: String) = when (muscle) {
    "Pectoraux" -> R.color.muscle_pectoraux
    "Dos" -> R.color.muscle_dos
    "Épaules" -> R.color.muscle_epaules
    "Biceps" -> R.color.muscle_biceps
    "Triceps" -> R.color.muscle_triceps
    "Quadriceps" -> R.color.muscle_quadriceps
    "Ischios" -> R.color.muscle_ischios
    "Fessiers" -> R.color.muscle_fessiers
    "Avant-bras" -> R.color.muscle_avant_bras
    "Adducteurs" -> R.color.muscle_adducteurs
    "Cardio" -> R.color.muscle_cardio
    "Étirements" -> R.color.muscle_etirements
    "Mollets" -> R.color.muscle_mollets
    "Abdos" -> R.color.muscle_abdos
    else -> R.color.primary
}

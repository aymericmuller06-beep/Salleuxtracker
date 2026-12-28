package com.example.salleuxtracker.ui.theme

import androidx.compose.ui.graphics.Color

val Background = Color(0xFF0B0E11)
val CardColor = Color(0xFF161A21)
val FieldColor = Color(0xFF20262F)
val Muted = Color(0xFF9AA4B0)

/** Vert forêt : fonds de boutons et de cartes mises en avant (texte blanc dessus). */
val Forest = Color(0xFF1C7A4A)
val ForestDeep = Color(0xFF12472D)
val ForestDark = Color(0xFF10291E)

/** Vert clair : textes et chiffres d'accent sur fond sombre. */
val Accent = Color(0xFF52D08F)
val Gold = Color(0xFFF2C14E)

/** Teinte des vignettes ; le nom du muscle est toujours écrit à côté. */
fun muscleColor(muscle: String) = when (muscle) {
    "Pectoraux" -> Color(0xFF2E9E62)
    "Dos" -> Color(0xFF2F7FB8)
    "Épaules" -> Color(0xFFC98A2B)
    "Biceps" -> Color(0xFF7A63C7)
    "Triceps" -> Color(0xFFB4568F)
    "Quadriceps" -> Color(0xFF1F9A98)
    "Ischios" -> Color(0xFF8A9A2F)
    "Fessiers" -> Color(0xFFC4603F)
    "Avant-bras" -> Color(0xFF9C6B4A)
    "Adducteurs" -> Color(0xFFB5506A)
    "Cardio" -> Color(0xFFC94F4F)
    "Étirements" -> Color(0xFF5E8C7E)
    "Mollets" -> Color(0xFF5A78C9)
    "Abdos" -> Color(0xFFB79A2C)
    else -> Forest
}

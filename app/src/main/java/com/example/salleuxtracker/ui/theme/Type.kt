package com.example.salleuxtracker.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import com.example.salleuxtracker.R

@OptIn(ExperimentalTextApi::class)
private val Jakarta = FontFamily(
    listOf(400, 500, 600, 700).map {
        Font(R.font.plus_jakarta_sans, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it)))
    },
)

private fun TextStyle.jakarta(weight: FontWeight? = null) =
    copy(fontFamily = Jakarta, fontWeight = weight ?: fontWeight, letterSpacing = 0.em)

val Typography = Typography().run {
    copy(
        displayMedium = displayMedium.jakarta(FontWeight.Bold),
        displaySmall = displaySmall.jakarta(FontWeight.Bold),
        headlineLarge = headlineLarge.jakarta(FontWeight.Bold),
        headlineMedium = headlineMedium.jakarta(FontWeight.Bold),
        headlineSmall = headlineSmall.jakarta(FontWeight.Bold),
        titleLarge = titleLarge.jakarta(FontWeight.SemiBold),
        titleMedium = titleMedium.jakarta(FontWeight.SemiBold),
        titleSmall = titleSmall.jakarta(FontWeight.SemiBold),
        bodyLarge = bodyLarge.jakarta(),
        bodyMedium = bodyMedium.jakarta(),
        bodySmall = bodySmall.jakarta(),
        labelLarge = labelLarge.jakarta(FontWeight.SemiBold),
        labelMedium = labelMedium.jakarta(),
        labelSmall = labelSmall.jakarta(),
    )
}

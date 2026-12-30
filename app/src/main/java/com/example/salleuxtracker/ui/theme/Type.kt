package com.example.salleuxtracker.ui.theme

import android.content.res.AssetManager
import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em

/** Lue dans assets et non dans res/font : depuis Android 16, le gras d'une police variable de res/font est ignoré. */
@OptIn(ExperimentalTextApi::class)
private fun jakarta(assets: AssetManager) = FontFamily(
    listOf(400, 500, 600, 700).map {
        Font("fonts/plus_jakarta_sans.ttf", assets, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it)))
    },
)

fun typography(assets: AssetManager) = Typography().run {
    val family = jakarta(assets)
    fun TextStyle.jakarta(weight: FontWeight? = null) = copy(fontFamily = family, fontWeight = weight ?: fontWeight, letterSpacing = 0.em)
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

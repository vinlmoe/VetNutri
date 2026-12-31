package fr.vetbrain.vetnutri_mp.Theme

import androidx.compose.material.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

private fun style(graisse: FontWeight, taille: TextUnit, espacement: TextUnit) =
    TextStyle(fontWeight = graisse, fontSize = taille, letterSpacing = espacement)

/** Styles de texte de Material 2 aux tailles de [AppSizes]. */
val VetNutriTypography = Typography(
    h1 = style(FontWeight.Light, AppSizes.fontSizeH1, (-1.5).sp),
    h2 = style(FontWeight.Light, AppSizes.fontSizeH2, (-0.5).sp),
    h3 = style(FontWeight.Normal, AppSizes.fontSizeH3, 0.sp),
    h4 = style(FontWeight.Normal, AppSizes.fontSizeH4, 0.25.sp),
    h5 = style(FontWeight.Normal, AppSizes.fontSizeH5, 0.sp),
    h6 = style(FontWeight.Medium, AppSizes.fontSizeH6, 0.15.sp),
    subtitle1 = style(FontWeight.Normal, AppSizes.fontSizeSubtitle1, 0.15.sp),
    subtitle2 = style(FontWeight.Medium, AppSizes.fontSizeSubtitle2, 0.1.sp),
    body1 = style(FontWeight.Normal, AppSizes.fontSizeBody1, 0.5.sp),
    body2 = style(FontWeight.Normal, AppSizes.fontSizeBody2, 0.25.sp),
    button = style(FontWeight.Medium, AppSizes.fontSizeBody2, 1.25.sp),
    caption = style(FontWeight.Normal, AppSizes.fontSizeCaption, 0.4.sp),
    overline = style(FontWeight.Normal, 10.sp, 1.5.sp)
)

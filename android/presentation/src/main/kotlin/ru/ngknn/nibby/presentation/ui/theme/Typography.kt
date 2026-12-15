@file:OptIn(ExperimentalTextApi::class)

package ru.ngknn.nibby.presentation.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import ru.ngknn.nibby.presentation.R

private val Manrope =
    FontFamily(
        Font(
            R.font.manrope_variable,
            weight = FontWeight.Bold,
            variationSettings = FontVariation.Settings(FontVariation.weight(700)),
        ),
    )

private val Roboto =
    FontFamily(
        Font(
            R.font.roboto_variable,
            weight = FontWeight.Normal,
            variationSettings = FontVariation.Settings(FontVariation.weight(400), FontVariation.width(100f)),
        ),
        Font(
            R.font.roboto_variable,
            weight = FontWeight.Bold,
            variationSettings = FontVariation.Settings(FontVariation.weight(700), FontVariation.width(100f)),
        ),
    )

private fun heading(
    size: Int,
    lineHeight: Int,
): TextStyle = roboto(size, lineHeight.sp, FontWeight.Bold).copy(fontFamily = Manrope)

private fun roboto(
    size: Int,
    lineHeight: TextUnit = TextUnit.Unspecified,
    weight: FontWeight = FontWeight.Normal,
): TextStyle =
    TextStyle(
        fontFamily = Roboto,
        fontWeight = weight,
        fontSize = size.sp,
        lineHeight = lineHeight,
        letterSpacing = 0.sp,
        platformStyle = PlatformTextStyle(includeFontPadding = false),
    )

/** Стили компонентов с отдельными параметрами в макете */
internal object NibbyTextStyles {
    val fieldValue = roboto(16)
    val fieldLabel = roboto(15)
    val fieldNote = roboto(14)
    val viewLabel = roboto(14, 20.sp, FontWeight.Bold)
    val tabLabel =
        roboto(11, 16.sp).copy(
            // Подписи панели на русском, даже если язык устройства другой
            localeList = LocaleList("ru"),
            lineBreak = LineBreak.Paragraph,
            hyphens = Hyphens.Auto,
        )
    val selectedTabLabel = tabLabel.copy(fontWeight = FontWeight.Bold)
    val offlineTitle = roboto(15, 21.sp, FontWeight.Bold)
    val offlineMessage = roboto(12, 17.sp)
    val errorTitle = roboto(17, 24.sp, FontWeight.Bold)
    val statusMessage = roboto(13, 19.sp)
}

private val BrandName = heading(29, 41)
private val FormTitle = heading(22, 31)
private val SectionTitle = heading(18, 26)

internal val NibbyTypography =
    Typography(
        displayLarge = BrandName,
        displayMedium = BrandName,
        displaySmall = BrandName,
        headlineLarge = FormTitle,
        headlineMedium = FormTitle,
        headlineSmall = FormTitle,
        titleLarge = SectionTitle,
        titleMedium = SectionTitle,
        titleSmall = heading(15, 21),
        bodyLarge = roboto(16, 23.sp),
        bodyMedium = roboto(14, 19.6.sp),
        bodySmall = NibbyTextStyles.statusMessage,
        labelLarge = roboto(14, 19.6.sp, FontWeight.Bold),
        labelMedium = NibbyTextStyles.fieldNote,
        labelSmall = NibbyTextStyles.offlineMessage,
    )

package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.dp
import com.example.ui.SyntaxPalette

private val DarkColorScheme =
  darkColorScheme(
    primary = CyanBright,
    onPrimary = OnCyanDark,
    primaryContainer = CyanContainerDark,
    onPrimaryContainer = OnCyanContainerDark,
    secondary = MintAccentDark,
    onSecondary = OnMintDark,
    secondaryContainer = MintContainerDark,
    onSecondaryContainer = OnMintContainerDark,
    tertiary = AmberSyntaxDark,
    onTertiary = OnAmberDark,
    background = ObsidianBg,
    onBackground = ObsidianText,
    surface = ObsidianSurface,
    onSurface = ObsidianText,
    surfaceVariant = ObsidianSurfaceVariant,
    onSurfaceVariant = ObsidianTextMuted,
    outline = ObsidianOutline,
    error = ErrorDark,
  )

private val LightColorScheme =
  lightColorScheme(
    primary = CyanDeep,
    onPrimary = OnCyanLight,
    primaryContainer = CyanContainerLight,
    onPrimaryContainer = OnCyanContainerLight,
    secondary = MintDeep,
    onSecondary = OnMintLight,
    secondaryContainer = MintContainerLight,
    onSecondaryContainer = OnMintContainerLight,
    tertiary = AmberDeep,
    onTertiary = OnCyanLight,
    background = SlateBgLight,
    onBackground = SlateTextLight,
    surface = SlateSurfaceLight,
    onSurface = SlateTextLight,
    surfaceVariant = SlateSurfaceVariantLight,
    onSurfaceVariant = SlateTextMutedLight,
    outline = SlateOutlineLight,
    error = ErrorLight,
  )

private val AppShapes =
  Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
  )

private val DarkSyntaxPalette =
  SyntaxPalette(
    keyword = SyntaxKeywordDark,
    type = SyntaxTypeDark,
    string = SyntaxStringDark,
    comment = SyntaxCommentDark,
    number = SyntaxNumberDark,
    tag = SyntaxTagDark,
    attr = SyntaxAttrDark,
    directive = SyntaxDirectiveDark,
    baseText = ObsidianText,
  )

private val LightSyntaxPalette =
  SyntaxPalette(
    keyword = SyntaxKeywordLight,
    type = SyntaxTypeLight,
    string = SyntaxStringLight,
    comment = SyntaxCommentLight,
    number = SyntaxNumberLight,
    tag = SyntaxTagLight,
    attr = SyntaxAttrLight,
    directive = SyntaxDirectiveLight,
    baseText = SlateTextLight,
  )

val LocalSyntaxPalette = staticCompositionLocalOf { DarkSyntaxPalette }

@Composable
fun DexForgeTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  content: @Composable () -> Unit,
) {
  val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
  val syntaxPalette = if (darkTheme) DarkSyntaxPalette else LightSyntaxPalette

  CompositionLocalProvider(LocalSyntaxPalette provides syntaxPalette) {
    MaterialTheme(
      colorScheme = colorScheme,
      typography = AppTypography,
      shapes = AppShapes,
      content = content,
    )
  }
}

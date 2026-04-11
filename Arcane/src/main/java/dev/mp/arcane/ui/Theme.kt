package dev.mp.arcane.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ArcaneTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val context = LocalContext.current

    // 1. Grab the base colors (Dynamic or Static)
    val baseColorScheme = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> darkColorScheme()
        else -> lightColorScheme()
    }

    // 2. Define the Grey Palette for "Arcane"
    val background = if (darkTheme) Color(0xFF111111) else Color.White
    val surfaceGrey = if (darkTheme) Color(0xFF1A1C1E) else Color(0xFFF2F2F7)
    val containerGrey = if (darkTheme) Color(0xFF2D2F31) else Color(0xFFE5E5EA)
    val outlineGrey = if (darkTheme) Color(0xFF44474A) else Color(0xFFD1D1D6)
    
    val primaryGrey = if (darkTheme) Color(0xFFE2E2E9) else Color(0xFF333333)
    val onPrimaryGrey = if (darkTheme) Color(0xFF1A1C1E) else Color.White

    // 3. Apply overrides to sub-background roles
    val arcaneColorScheme = baseColorScheme.copy(
        primary = primaryGrey,
        onPrimary = onPrimaryGrey,
        primaryContainer = containerGrey,
        onPrimaryContainer = primaryGrey,
        
        secondary = primaryGrey,
        onSecondary = onPrimaryGrey,
        secondaryContainer = containerGrey,
        onSecondaryContainer = primaryGrey,
        
        tertiary = primaryGrey,
        onTertiary = onPrimaryGrey,
        tertiaryContainer = containerGrey,
        onTertiaryContainer = primaryGrey,

        background = background,
        surface = surfaceGrey,
        surfaceVariant = containerGrey,
        // Container roles handle cards, sheets, and dialog backgrounds
        surfaceContainerLowest = background,
        surfaceContainerLow = surfaceGrey,
        surfaceContainer = containerGrey,
        surfaceContainerHigh = containerGrey,
        surfaceContainerHighest = containerGrey,
        // Adjust outline to match the grey aesthetic
        outline = outlineGrey,
        outlineVariant = outlineGrey
    )

    val shapes = Shapes(
        largeIncreased = RoundedCornerShape(36.0.dp),
        medium = RoundedCornerShape(16.0.dp) // Standard for cards
    )

    MaterialExpressiveTheme(
        colorScheme = arcaneColorScheme,
        shapes = shapes,
        content = content
    )
}
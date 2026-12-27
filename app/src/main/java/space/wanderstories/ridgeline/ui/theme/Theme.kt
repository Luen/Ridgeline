package space.wanderstories.ridgeline.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val FieldDarkColorScheme = darkColorScheme(
    primary = SignalOrange,
    onPrimary = OnSignalOrange,
    primaryContainer = SignalOrangeContainer,
    onPrimaryContainer = OnSignalOrangeContainer,
    secondary = GlacierMint,
    onSecondary = OnGlacierMint,
    secondaryContainer = GlacierMintContainer,
    onSecondaryContainer = OnGlacierMintContainer,
    tertiary = SummitAmber,
    onTertiary = OnSummitAmber,
    tertiaryContainer = SummitAmberContainer,
    onTertiaryContainer = OnSummitAmberContainer,
    background = ObsidianPine,
    onBackground = ChalkParchment,
    surface = BasaltSurface,
    onSurface = ChalkParchment,
    surfaceVariant = SlateMossContainer,
    onSurfaceVariant = LichenMuted,
    surfaceContainerLowest = ObsidianPine,
    surfaceContainerLow = BasaltSurface,
    surfaceContainer = SlateMossContainer,
    surfaceContainerHigh = DeepSpruceContainer,
    surfaceContainerHighest = Color(0xFF2B3D35),
    outline = RidgeOutline,
    outlineVariant = RidgeOutlineVariant,
    error = HazardCrimson,
    onError = OnHazardCrimson,
    errorContainer = HazardCrimsonContainer,
    onErrorContainer = Color(0xFFFFDAD6)
)

private val TopoDaylightColorScheme = lightColorScheme(
    primary = DaylightOrange,
    onPrimary = Color.White,
    primaryContainer = DaylightOrangeContainer,
    onPrimaryContainer = Color(0xFF421200),
    secondary = DaylightTeal,
    onSecondary = Color.White,
    secondaryContainer = DaylightTealContainer,
    onSecondaryContainer = Color(0xFF002117),
    tertiary = DaylightAmber,
    onTertiary = Color.White,
    tertiaryContainer = DaylightAmberContainer,
    onTertiaryContainer = Color(0xFF2B1A00),
    background = TopoParchment,
    onBackground = TopoInk,
    surface = TopoPaperSurface,
    onSurface = TopoInk,
    surfaceVariant = TopoCardSurface,
    onSurfaceVariant = TopoInkMuted,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = TopoPaperSurface,
    surfaceContainer = TopoCardSurface,
    surfaceContainerHigh = TopoElevatedSurface,
    surfaceContainerHighest = Color(0xFFD8CEBC),
    outline = TopoBorder,
    outlineVariant = Color(0xFFDBD2C1),
    error = DaylightCrimson,
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002)
)

val RidgelineShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun RidgelineTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) FieldDarkColorScheme else TopoDaylightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = RidgelineTypography,
        shapes = RidgelineShapes,
        content = content
    )
}

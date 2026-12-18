package id.laprax.linefollower.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Palet gelap telemetri dengan aksen amber hangat agar indikator status (hijau/merah)
// tetap menjadi fokus utama di lapangan.
private val Colors = darkColorScheme(
    primary = Color(0xFFE9B44C),
    onPrimary = Color(0xFF17130B),
    primaryContainer = Color(0xFF332917),
    onPrimaryContainer = Color(0xFFF7DDA4),
    secondary = Color(0xFF6FB3A0),
    onSecondary = Color(0xFF0C1A16),
    secondaryContainer = Color(0xFF1B332C),
    onSecondaryContainer = Color(0xFFB7E4D7),
    background = Color(0xFF0D1117),
    onBackground = Color(0xFFF0F4F8),
    surface = Color(0xFF161B22),
    onSurface = Color(0xFFF0F4F8),
    surfaceVariant = Color(0xFF1F2630),
    onSurfaceVariant = Color(0xFF8B98A5),
    outline = Color(0xFF2D3744),
    outlineVariant = Color(0xFF222A34),
    error = Color(0xFFF06458),
    onError = Color(0xFF1E0B09),
    errorContainer = Color(0xFF381A17),
    onErrorContainer = Color(0xFFFFB4AC),
)

private val LfTypography = Typography(
    titleLarge = TextStyle(
        fontSize = 20.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.2).sp,
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.sp,
    ),
    titleSmall = TextStyle(
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.2.sp,
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 17.sp,
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.3.sp,
    ),
    labelSmall = TextStyle(
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.4.sp,
    ),
)

private val LfShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
)

@Composable
fun LfTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = Colors,
        typography = LfTypography,
        shapes = LfShapes,
        content = content,
    )
}
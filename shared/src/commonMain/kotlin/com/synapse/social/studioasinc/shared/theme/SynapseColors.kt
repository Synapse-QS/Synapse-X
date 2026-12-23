package com.synapse.social.studioasinc.shared.theme

data class SynapseColorScheme(
    val primary: Long,
    val onPrimary: Long,
    val primaryContainer: Long,
    val onPrimaryContainer: Long,
    val secondary: Long,
    val onSecondary: Long,
    val secondaryContainer: Long,
    val onSecondaryContainer: Long,
    val tertiary: Long,
    val onTertiary: Long,
    val tertiaryContainer: Long,
    val onTertiaryContainer: Long,
    val error: Long,
    val onError: Long,
    val errorContainer: Long,
    val onErrorContainer: Long,
    val success: Long,
    val onSuccess: Long,
    val successContainer: Long,
    val onSuccessContainer: Long,
    val warning: Long,
    val onWarning: Long,
    val warningContainer: Long,
    val onWarningContainer: Long,
    val info: Long,
    val onInfo: Long,
    val infoContainer: Long,
    val onInfoContainer: Long,
    val statusOnline: Long,
    val statusOffline: Long,
    val statusRead: Long,
    val background: Long,
    val onBackground: Long,
    val surface: Long,
    val onSurface: Long,
    val surfaceVariant: Long,
    val onSurfaceVariant: Long,
    val outline: Long,
    val outlineVariant: Long,
    val scrim: Long,
    val inverseSurface: Long,
    val inverseOnSurface: Long,
    val inversePrimary: Long,
    val surfaceTint: Long,
    val surfaceContainerLowest: Long,
    val surfaceContainerLow: Long,
    val surfaceContainer: Long,
    val surfaceContainerHigh: Long,
    val surfaceContainerHighest: Long
)

object SynapseColors {
    // Brand identity - Synapse Blue (Harmonized M3 Primary Tones)
    val Blue = 0xFF0061A4

    // Status colors
    val StatusOnline = 0xFF2E7D32
    val StatusRead = 0xFF0288D1
    val StatusOffline = 0xFF757575

    // Chat Preset Harmonized Color Tokens
    val OceanDarkContainer = 0xFF00497D
    val OceanLightContainer = 0xFFE0F2FE
    val OceanDarkOnContainer = 0xFFC2E8FF
    val OceanLightOnContainer = 0xFF001D33

    val ForestDarkContainer = 0xFF00391A
    val ForestLightContainer = 0xFFE8F5E9
    val ForestDarkOnContainer = 0xFF86F8AC
    val ForestLightOnContainer = 0xFF00210C

    val SunsetDarkContainer = 0xFF5C1D00
    val SunsetLightContainer = 0xFFFBE9E7
    val SunsetDarkOnContainer = 0xFFFFDBCF
    val SunsetLightOnContainer = 0xFF380B00

    val MonochromeDarkContainer = 0xFF424242
    val MonochromeLightContainer = 0xFFE0E0E0
    val MonochromeDarkOnContainer = 0xFFF5F5F5
    val MonochromeLightOnContainer = 0xFF212121

    // Interaction colors
    val InteractionIconDefault = 0xFF71767B
    val InteractionLikeActive = 0xFFF91880
    val InteractionRepostActive = 0xFF00BA7C

    val Light = SynapseColorScheme(
        primary = 0xFF1D9BF0,
        onPrimary = 0xFFFFFFFF,
        primaryContainer = 0xFFE8F5FE,
        onPrimaryContainer = 0xFF0F1419,
        secondary = 0xFF536471,
        onSecondary = 0xFFFFFFFF,
        secondaryContainer = 0xFFD7E3F8,
        onSecondaryContainer = 0xFF101C2B,
        tertiary = 0xFF6B5778,
        onTertiary = 0xFFFFFFFF,
        tertiaryContainer = 0xFFF2DAFF,
        onTertiaryContainer = 0xFF251431,
        error = 0xFFBA1A1A,
        onError = 0xFFFFFFFF,
        errorContainer = 0xFFFFDAD6,
        onErrorContainer = 0xFF410002,
        success = 0xFF1B6D33,
        onSuccess = 0xFFFFFFFF,
        successContainer = 0xFFA7F5B1,
        onSuccessContainer = 0xFF00210B,
        warning = 0xFF7D5300,
        onWarning = 0xFFFFFFFF,
        warningContainer = 0xFFFFDEAE,
        onWarningContainer = 0xFF281800,
        info = 0xFF006399,
        onInfo = 0xFFFFFFFF,
        infoContainer = 0xFFCEE5FF,
        onInfoContainer = 0xFF001D32,
        statusOnline = 0xFF2E7D32,
        statusOffline = 0xFF757575,
        statusRead = 0xFF0288D1,
        background = 0xFFFFFFFF,
        onBackground = 0xFF0F1419,
        surface = 0xFFFFFFFF,
        onSurface = 0xFF0F1419,
        surfaceVariant = 0xFFEFF3F4,
        onSurfaceVariant = 0xFF536471,
        outline = 0xFFCFD9DE,
        outlineVariant = 0xFFEFF3F4,
        scrim = 0xFF000000,
        inverseSurface = 0xFF2E3036,
        inverseOnSurface = 0xFFF0F0F7,
        inversePrimary = 0xFF9ECAFF,
        surfaceTint = 0xFF0061A4,
        surfaceContainerLowest = 0xFFFFFFFF,
        surfaceContainerLow = 0xFFF7F9F9,
        surfaceContainer = 0xFFEFF3F4,
        surfaceContainerHigh = 0xFFE7ECF0,
        surfaceContainerHighest = 0xFFCFD9DE
    )

    val Dark = SynapseColorScheme(
        primary = 0xFF1D9BF0,
        onPrimary = 0xFFFFFFFF,
        primaryContainer = 0xFF0A2E4A,
        onPrimaryContainer = 0xFFE7F3FE,
        secondary = 0xFF71767B,
        onSecondary = 0xFF253140,
        secondaryContainer = 0xFF3B4858,
        onSecondaryContainer = 0xFFD7E3F8,
        tertiary = 0xFFD6BEE4,
        onTertiary = 0xFF3B2947,
        tertiaryContainer = 0xFF533F5F,
        onTertiaryContainer = 0xFFF2DAFF,
        error = 0xFFFFB4AB,
        onError = 0xFF690005,
        errorContainer = 0xFF93000A,
        onErrorContainer = 0xFFFFDAD6,
        success = 0xFF8CDB96,
        onSuccess = 0xFF003914,
        successContainer = 0xFF005321,
        onSuccessContainer = 0xFFA7F5B1,
        warning = 0xFFFBB849,
        onWarning = 0xFF422B00,
        warningContainer = 0xFF5F3E00,
        onWarningContainer = 0xFFFFDEAE,
        info = 0xFF96CCFF,
        onInfo = 0xFF003353,
        infoContainer = 0xFF004B75,
        onInfoContainer = 0xFFCEE5FF,
        statusOnline = 0xFF81C784,
        statusOffline = 0xFFBDBDBD,
        statusRead = 0xFF4FC3F7,
        background = 0xFF000000,
        onBackground = 0xFFE7E9EA,
        surface = 0xFF000000,
        onSurface = 0xFFE7E9EA,
        surfaceVariant = 0xFF2F3336,
        onSurfaceVariant = 0xFF71767B,
        outline = 0xFF2F3336,
        outlineVariant = 0xFF2F3336,
        scrim = 0xFF000000,
        inverseSurface = 0xFFE1E2E8,
        inverseOnSurface = 0xFF2E3036,
        inversePrimary = 0xFF0061A4,
        surfaceTint = 0xFF9ECAFF,
        surfaceContainerLowest = 0xFF000000,
        surfaceContainerLow = 0xFF0A0A0A,
        surfaceContainer = 0xFF16181C,
        surfaceContainerHigh = 0xFF1D1F23,
        surfaceContainerHighest = 0xFF2F3336
    )
}
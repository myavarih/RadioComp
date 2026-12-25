package com.luc4n3x.levyra.ui.i18n

internal val offlineHomeKeys: Set<String> = linkedSetOf(
    "offlineHomeTitle",
    "offlineHomeMessage",
    "offlineHomeRetry",
    "offlineHomeDownloads",
    "offlineHomePlaylists",
    "offlineHomeFavorites",
    "offlineHomeRecent",
    "homeRemoteUnavailable",
    "homeRemoteEmpty",
    "localModeTitle",
    "localModeSubtitle",
    "localModeChipLabel",
    "localModeHomeMessage",
    "localModeEmptyTitle",
    "localModeEmptySubtitle",
    "localModeTurnOff",
    "localModeScanAction"
)

internal fun offlineHomeLocalizationEntries(code: String): Map<String, String> =
    coreOverlayEntries(code, offlineHomeKeys)

internal fun offlineHomeLocalizationCodes(): Set<String> = supportedLocalizationCodes()

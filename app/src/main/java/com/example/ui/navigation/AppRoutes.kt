package com.example.ui.navigation

import kotlinx.serialization.Serializable

sealed interface AppRoute {
    @Serializable data object Splash : AppRoute
    @Serializable data object Welcome : AppRoute
    @Serializable data class WakeWordSetup(val isOnboarding: Boolean = false) : AppRoute
    @Serializable data object Home : AppRoute
    @Serializable data object VoiceSetup : AppRoute
    @Serializable data object SoundTest : AppRoute
    @Serializable data object Sensitivity : AppRoute
    @Serializable data object RecoveryCard : AppRoute
    @Serializable data object RecoverPhone : AppRoute
    @Serializable data class MapView(val deviceId: String = "") : AppRoute
    @Serializable data class DeviceDetails(val deviceId: String = "") : AppRoute
    @Serializable data object AlertHistory : AppRoute
    @Serializable data object PrivacySecurity : AppRoute
    @Serializable data object Help : AppRoute
    @Serializable data object Settings : AppRoute
}

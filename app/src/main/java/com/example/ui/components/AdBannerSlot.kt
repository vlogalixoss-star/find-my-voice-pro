package com.example.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.core.ads.AdManager

/**
 * Unobtrusive AdMob Banner slot that automatically hides when:
 * - AdMob keys are absent/disabled
 * - User disables ads in Settings
 * - Active Finding or Alert mode is running (per project privacy & safety rules)
 */
@Composable
fun AdBannerSlot(
    adsEnabledByUser: Boolean,
    isFindingOrAlertActive: Boolean,
    modifier: Modifier = Modifier
) {
    if (!adsEnabledByUser || isFindingOrAlertActive || !AdManager.isConfigured()) {
        return
    }
    AndroidView(
        factory = { context ->
            AdManager.createBannerAdView(context) ?: android.view.View(context)
        },
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
    )
}

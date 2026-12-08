package com.example.core.ads

import android.app.Activity
import android.content.Context
import android.util.Log
import com.example.BuildConfig
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback

/**
 * Optional AdMob integration using Test IDs during development.
 * Automatically disables ads when keys are omitted, user disables ads, or during active Finding/Alert states.
 */
object AdManager {
    private const val TAG = "AdManager"
    private var initialized = false
    private var interstitialAd: InterstitialAd? = null

    fun isConfigured(): Boolean {
        return try {
            val enabledFlag = BuildConfig.ADMOB_ENABLED.equals("true", ignoreCase = true)
            val bannerId = BuildConfig.ADMOB_BANNER_ID
            enabledFlag && bannerId.isNotBlank()
        } catch (_: Exception) {
            false
        }
    }

    fun bannerAdUnitId(): String {
        return try {
            BuildConfig.ADMOB_BANNER_ID
        } catch (_: Exception) {
            ""
        }
    }

    fun interstitialAdUnitId(): String {
        return try {
            BuildConfig.ADMOB_INTERSTITIAL_ID
        } catch (_: Exception) {
            ""
        }
    }

    fun initializeIfConfigured(context: Context) {
        if (initialized || !isConfigured()) return
        try {
            MobileAds.initialize(context.applicationContext) {
                initialized = true
                preloadInterstitial(context.applicationContext)
            }
        } catch (e: Exception) {
            Log.w(TAG, "AdMob init skipped: ${e.message}")
        }
    }

    fun createBannerAdView(context: Context): AdView? {
        if (!isConfigured()) return null
        val unitId = bannerAdUnitId()
        if (unitId.isBlank()) return null
        return try {
            AdView(context).apply {
                setAdSize(AdSize.BANNER)
                adUnitId = unitId
                loadAd(AdRequest.Builder().build())
            }
        } catch (_: Exception) {
            null
        }
    }

    fun preloadInterstitial(context: Context) {
        if (!isConfigured()) return
        val unitId = interstitialAdUnitId()
        if (unitId.isBlank()) return
        try {
            InterstitialAd.load(
                context.applicationContext,
                unitId,
                AdRequest.Builder().build(),
                object : InterstitialAdLoadCallback() {
                    override fun onAdLoaded(ad: InterstitialAd) {
                        interstitialAd = ad
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        interstitialAd = null
                    }
                }
            )
        } catch (_: Exception) {
        }
    }

    fun showInterstitialIfReady(activity: Activity?, adsAllowedInContext: Boolean) {
        if (activity == null || !adsAllowedInContext || !isConfigured()) return
        val ad = interstitialAd ?: return
        interstitialAd = null
        try {
            ad.show(activity)
            preloadInterstitial(activity.applicationContext)
        } catch (_: Exception) {
        }
    }
}

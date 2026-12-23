package com.tesiqnumerasi.id;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.LayoutInflater;
import android.view.View;
import android.webkit.WebView;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.ProcessLifecycleOwner;

import com.google.android.gms.ads.AdError;
import com.google.android.gms.ads.AdListener;
import com.google.android.gms.ads.AdLoader;
import com.google.android.gms.ads.AdRequest;
import com.google.android.gms.ads.FullScreenContentCallback;
import com.google.android.gms.ads.LoadAdError;
import com.google.android.gms.ads.MobileAds;
import com.google.android.gms.ads.RequestConfiguration;
import com.google.android.gms.ads.VideoOptions;
import com.google.android.gms.ads.appopen.AppOpenAd;
import com.google.android.gms.ads.interstitial.InterstitialAd;
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback;
import com.google.android.gms.ads.nativead.MediaView;
import com.google.android.gms.ads.nativead.NativeAd;
import com.google.android.gms.ads.nativead.NativeAdOptions;
import com.google.android.gms.ads.nativead.NativeAdView;
import com.google.android.ump.ConsentInformation;
import com.google.android.ump.ConsentInformation.PrivacyOptionsRequirementStatus;
import com.google.android.ump.ConsentRequestParameters;
import com.google.android.ump.UserMessagingPlatform;

public class AdManager implements DefaultLifecycleObserver {

    // WAJIB ganti Test Unit ID di bawah dengan Unit ID Produksi AdMob Anda sebelum rilis!
    private static final String AD_UNIT_APP_OPEN = "ca-app-pub-3940256099942544/9257395921";
    private static final String AD_UNIT_NATIVE = "ca-app-pub-3940256099942544/2247696110";
    private static final String AD_UNIT_INTERSTITIAL = "ca-app-pub-3940256099942544/1033173712";

    // Batas waktu & jeda aman kebijakan AdMob (anti-spam & anti-stacking)
    private static final long APP_OPEN_EXPIRY_MS = 4L * 3600L * 1000L;     // 4 jam
    private static final long APP_OPEN_COOLDOWN_MS = 60_000L;              // 60 detik
    private static final long COLD_START_TIMEOUT_MS = 3_500L;              // Maks tunggu 3,5 detik
    private static final long INTERSTITIAL_COOLDOWN_MS = 45_000L;          // 45 detik
    private static final long NATIVE_REFRESH_COOLDOWN_MS = 60_000L;        // 60 detik
    private static final long BASE_RETRY_DELAY_MS = 10_000L;               // 10 detik
    private static final long MAX_RETRY_DELAY_MS = 60_000L;                // 60 detik

    private final Activity activity;
    private final WebView webView;
    private final FrameLayout nativeAdContainer;
    private final View nativeAdDivider;
    private final Runnable onSplashFinished;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ConsentInformation consentInformation;

    private AppOpenAd appOpenAd;
    private InterstitialAd interstitialAd;
    private NativeAd currentNativeAd;

    private boolean isSdkInitialized = false;
    private boolean isConsentFormShowing = false;
    private volatile boolean privacyOptionsRequired = false;
    private boolean isContentReady = false;
    private boolean isGameplayActive = false;
    private boolean isNativeAllowedByWeb = true;
    private boolean isOffline = false;
    private boolean isActivityResumed = false;
    private boolean isDestroyed = false;

    private boolean isShowingFullScreenAd = false;
    private boolean isColdStartCompleted = false;
    private boolean suppressNextAppOpen = false;

    private boolean isLoadingAppOpen = false;
    private boolean isLoadingInterstitial = false;
    private boolean isLoadingNative = false;

    private long appOpenLoadTimeMs = 0L;
    private long lastFullScreenAdDismissMs = 0L;
    private long lastInterstitialDismissMs = 0L;
    private long lastNativeLoadMs = 0L;

    private int appOpenRetryCount = 0;
    private int interstitialRetryCount = 0;
    private int nativeRetryCount = 0;

    private final Runnable coldStartTimeoutRunnable = this::completeColdStart;
    private final Runnable appOpenRetryRunnable = this::loadAppOpenAd;
    private final Runnable interstitialRetryRunnable = this::loadInterstitialAd;
    private final Runnable nativeRetryRunnable = this::loadNativeAdvancedAd;

    public AdManager(@NonNull Activity activity,
                     @NonNull WebView webView,
                     @NonNull FrameLayout nativeAdContainer,
                     @NonNull View nativeAdDivider,
                     @NonNull Runnable onSplashFinished) {
        this.activity = activity;
        this.webView = webView;
        this.nativeAdContainer = nativeAdContainer;
        this.nativeAdDivider = nativeAdDivider;
        this.onSplashFinished = onSplashFinished;
        this.consentInformation = UserMessagingPlatform.getConsentInformation(activity);

        ProcessLifecycleOwner.get().getLifecycle().addObserver(this);
        scheduleColdStartTimeout();
        requestConsentAndInitializeAds();
    }

    // =========================================================================
    // 0. UMP CONSENT & INISIALISASI ADMOB (AUDIENS UMUM 13+ / AD_ID AKTIF)
    // =========================================================================
    private void requestConsentAndInitializeAds() {
        if (isDestroyed) return;

        ConsentRequestParameters params = new ConsentRequestParameters.Builder().build();

        consentInformation.requestConsentInfoUpdate(
                activity,
                params,
                () -> {
                    if (isDestroyed) return;
                    updatePrivacyRequirementFlag();

                    if (consentInformation.getConsentStatus() == ConsentInformation.ConsentStatus.REQUIRED) {
                        // Jeda timeout splash selama pengguna membaca dialog persetujuan privasi
                        mainHandler.removeCallbacks(coldStartTimeoutRunnable);
                        isConsentFormShowing = true;
                    }

                    UserMessagingPlatform.loadAndShowConsentFormIfRequired(
                            activity,
                            loadAndShowError -> {
                                isConsentFormShowing = false;
                                if (isDestroyed) return;
                                updatePrivacyRequirementFlag();

                                if (canRequestAds()) {
                                    initializeMobileAdsOnce();
                                    if (!isColdStartCompleted) {
                                        scheduleColdStartTimeout();
                                    }
                                } else {
                                    completeColdStart();
                                }
                            }
                    );
                },
                requestConsentError -> {
                    if (isDestroyed) return;
                    if (canRequestAds()) {
                        initializeMobileAdsOnce();
                    } else {
                        completeColdStart();
                    }
                }
        );

        // Untuk pengguna lama yang sudah punya izin valid, muat iklan segera tanpa menunggu server UMP
        if (canRequestAds()) {
            initializeMobileAdsOnce();
        }
    }

    private void updatePrivacyRequirementFlag() {
        privacyOptionsRequired = consentInformation.getPrivacyOptionsRequirementStatus()
                == PrivacyOptionsRequirementStatus.REQUIRED;
    }

    public boolean isPrivacyOptionsRequired() {
        return privacyOptionsRequired;
    }

    public void showPrivacyOptionsForm() {
        mainHandler.post(() -> {
            if (isDestroyed || activity.isFinishing() || activity.isDestroyed()) return;
            isConsentFormShowing = true;
            UserMessagingPlatform.showPrivacyOptionsForm(activity, formError -> {
                isConsentFormShowing = false;
                updatePrivacyRequirementFlag();
                if (!isDestroyed && canRequestAds()) {
                    initializeMobileAdsOnce();
                    preloadAllMissingAds();
                }
            });
        });
    }

    private boolean canRequestAds() {
        return consentInformation != null && consentInformation.canRequestAds();
    }

    private void initializeMobileAdsOnce() {
        if (isDestroyed || isSdkInitialized) return;
        isSdkInitialized = true;

        // Audiens umum (13+): AD_ID aktif sesuai AndroidManifest & Play Console
        RequestConfiguration config = new RequestConfiguration.Builder()
                .setTagForChildDirectedTreatment(RequestConfiguration.TAG_FOR_CHILD_DIRECTED_TREATMENT_UNSPECIFIED)
                .setTagForUnderAgeOfConsent(RequestConfiguration.TAG_FOR_UNDER_AGE_OF_CONSENT_UNSPECIFIED)
                .setMaxAdContentRating(RequestConfiguration.MAX_AD_CONTENT_RATING_PG)
                .build();
        MobileAds.setRequestConfiguration(config);

        MobileAds.initialize(activity.getApplicationContext(), initializationStatus ->
                mainHandler.post(() -> {
                    if (isDestroyed) return;
                    preloadAllMissingAds();
                })
        );
    }

    private void preloadAllMissingAds() {
        if (isDestroyed || !isSdkInitialized || isOffline || !canRequestAds()) return;
        if (!isAppOpenAdAvailable()) loadAppOpenAd();
        if (interstitialAd == null) loadInterstitialAd();
        if (currentNativeAd == null) loadNativeAdvancedAd();
    }

    private void scheduleColdStartTimeout() {
        if (isColdStartCompleted) return;
        mainHandler.removeCallbacks(coldStartTimeoutRunnable);
        mainHandler.postDelayed(coldStartTimeoutRunnable, COLD_START_TIMEOUT_MS);
    }

    public void completeColdStart() {
        mainHandler.post(() -> {
            mainHandler.removeCallbacks(coldStartTimeoutRunnable);
            if (!isColdStartCompleted) {
                isColdStartCompleted = true;
                onSplashFinished.run();
            }
        });
    }

    public void onNetworkRestored() {
        mainHandler.post(() -> {
            if (isDestroyed) return;
            isOffline = false;
            if (!isSdkInitialized) {
                requestConsentAndInitializeAds();
            } else {
                preloadAllMissingAds();
            }
            updateNativeContainerVisibility();
        });
    }

    public void setOffline(boolean offline) {
        mainHandler.post(() -> {
            this.isOffline = offline;
            updateNativeContainerVisibility();
        });
    }

    public void suppressNextAppOpen() {
        this.suppressNextAppOpen = true;
    }

    public void onContentReady() {
        mainHandler.post(() -> {
            if (isDestroyed) return;
            isContentReady = true;
            preloadAllMissingAds();
            updateNativeContainerVisibility();
        });
    }

    public void setGameplayActive(boolean active) {
        mainHandler.post(() -> {
            boolean wasActive = this.isGameplayActive;
            this.isGameplayActive = active;
            updateNativeContainerVisibility();

            // Segarkan Native Ad dengan cooldown aman saat kembali dari sesi tes/kuis
            if (wasActive && !active && !isOffline) {
                long elapsed = SystemClock.elapsedRealtime() - lastNativeLoadMs;
                if (currentNativeAd == null || elapsed >= NATIVE_REFRESH_COOLDOWN_MS) {
                    loadNativeAdvancedAd();
                }
            }
        });
    }

    public void setNativeAdVisible(boolean visible) {
        mainHandler.post(() -> {
            this.isNativeAllowedByWeb = visible;
            updateNativeContainerVisibility();
        });
    }

    private void updateNativeContainerVisibility() {
        boolean shouldShow = !isDestroyed
                && isContentReady
                && !isGameplayActive
                && isNativeAllowedByWeb
                && !isShowingFullScreenAd
                && !isConsentFormShowing
                && !isOffline
                && currentNativeAd != null;
        int vis = shouldShow ? View.VISIBLE : View.GONE;
        nativeAdContainer.setVisibility(vis);
        nativeAdDivider.setVisibility(vis);
    }

    private AdRequest buildAdRequest() {
        return new AdRequest.Builder().build();
    }

    private long computeBackoffMs(int retryCount) {
        long delay = BASE_RETRY_DELAY_MS << Math.min(retryCount, 3);
        return Math.min(delay, MAX_RETRY_DELAY_MS);
    }

    // =========================================================================
    // 1. APP OPEN AD (PEMBUKAAN APLIKASI: COLD START & WARM RESUME)
    // =========================================================================
    public void loadAppOpenAd() {
        if (isDestroyed || !isSdkInitialized || isLoadingAppOpen || isOffline || !canRequestAds()) return;
        if (isAppOpenAdAvailable()) return;

        isLoadingAppOpen = true;
        mainHandler.removeCallbacks(appOpenRetryRunnable);

        AppOpenAd.load(
                activity,
                AD_UNIT_APP_OPEN,
                buildAdRequest(),
                new AppOpenAd.AppOpenAdLoadCallback() {
                    @Override
                    public void onAdLoaded(@NonNull AppOpenAd ad) {
                        isLoadingAppOpen = false;
                        if (isDestroyed) return;

                        appOpenAd = ad;
                        appOpenRetryCount = 0;
                        appOpenLoadTimeMs = SystemClock.elapsedRealtime();

                        // Jika masih dalam jendela cold start 3,5 detik, tampilkan segera
                        if (!isColdStartCompleted
                                && !isShowingFullScreenAd
                                && !isConsentFormShowing
                                && isActivityResumed
                                && !isGameplayActive
                                && !isOffline) {
                            showAppOpenAdInternal(true);
                        }
                    }

                    @Override
                    public void onAdFailedToLoad(@NonNull LoadAdError loadAdError) {
                        isLoadingAppOpen = false;
                        if (isDestroyed) return;
                        appOpenRetryCount++;
                        mainHandler.postDelayed(appOpenRetryRunnable, computeBackoffMs(appOpenRetryCount - 1));
                    }
                }
        );
    }

    private boolean isAppOpenAdAvailable() {
        if (appOpenAd == null) return false;
        return (SystemClock.elapsedRealtime() - appOpenLoadTimeMs) < APP_OPEN_EXPIRY_MS;
    }

    @Override
    public void onStart(@NonNull LifecycleOwner owner) {
        mainHandler.post(() -> {
            if (isDestroyed || !isColdStartCompleted || !isSdkInitialized || isOffline) return;

            if (suppressNextAppOpen) {
                suppressNextAppOpen = false;
                return;
            }
            if (isGameplayActive || isShowingFullScreenAd || isConsentFormShowing) {
                return;
            }
            if (!ProcessLifecycleOwner.get().getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.STARTED)) {
                return;
            }
            long now = SystemClock.elapsedRealtime();
            if (lastFullScreenAdDismissMs > 0 && (now - lastFullScreenAdDismissMs) < APP_OPEN_COOLDOWN_MS) {
                return;
            }
            if (!isAppOpenAdAvailable()) {
                loadAppOpenAd();
                return;
            }
            showAppOpenAdInternal(false);
        });
    }

    private void showAppOpenAdInternal(boolean fromColdStart) {
        if (isDestroyed || activity.isFinishing() || activity.isDestroyed() || isShowingFullScreenAd || appOpenAd == null) {
            if (fromColdStart) completeColdStart();
            return;
        }

        if (fromColdStart) {
            mainHandler.removeCallbacks(coldStartTimeoutRunnable);
        }

        appOpenAd.setFullScreenContentCallback(new FullScreenContentCallback() {
            @Override
            public void onAdShowedFullScreenContent() {
                isShowingFullScreenAd = true;
                updateNativeContainerVisibility();
                evaluateJs("if(window.onAppOpenAdOpened){window.onAppOpenAdOpened();}");
            }

            @Override
            public void onAdDismissedFullScreenContent() {
                isShowingFullScreenAd = false;
                appOpenAd = null;
                lastFullScreenAdDismissMs = SystemClock.elapsedRealtime();
                if (fromColdStart) completeColdStart();
                updateNativeContainerVisibility();
                evaluateJs("if(window.onAppOpenAdClosed){window.onAppOpenAdClosed();}");
                loadAppOpenAd();
            }

            @Override
            public void onAdFailedToShowFullScreenContent(@NonNull AdError adError) {
                isShowingFullScreenAd = false;
                appOpenAd = null;
                if (fromColdStart) completeColdStart();
                updateNativeContainerVisibility();
                evaluateJs("if(window.onAppOpenAdClosed){window.onAppOpenAdClosed();}");
                loadAppOpenAd();
            }
        });

        appOpenAd.show(activity);
    }

    // =========================================================================
    // 2. NATIVE ADVANCED AD (NON-OVERLAP DI BAWAH WEBVIEW)
    // =========================================================================
    public void loadNativeAdvancedAd() {
        if (isDestroyed || !isSdkInitialized || isLoadingNative || isOffline || !canRequestAds()) return;
        if (activity.isFinishing() || activity.isDestroyed()) return;

        isLoadingNative = true;
        mainHandler.removeCallbacks(nativeRetryRunnable);

        VideoOptions videoOptions = new VideoOptions.Builder()
                .setStartMuted(true)
                .build();

        NativeAdOptions adOptions = new NativeAdOptions.Builder()
                .setAdChoicesPlacement(NativeAdOptions.ADCHOICES_TOP_RIGHT)
                .setVideoOptions(videoOptions)
                .build();

        AdLoader adLoader = new AdLoader.Builder(activity, AD_UNIT_NATIVE)
                .forNativeAd(nativeAd -> {
                    isLoadingNative = false;
                    if (isDestroyed || activity.isFinishing() || activity.isDestroyed()) {
                        nativeAd.destroy();
                        return;
                    }
                    if (currentNativeAd != null) {
                        currentNativeAd.destroy();
                    }
                    currentNativeAd = nativeAd;
                    nativeRetryCount = 0;
                    lastNativeLoadMs = SystemClock.elapsedRealtime();

                    NativeAdView adView = (NativeAdView) LayoutInflater.from(activity)
                            .inflate(R.layout.ad_native_layout, nativeAdContainer, false);
                    populateNativeAdView(nativeAd, adView);

                    nativeAdContainer.removeAllViews();
                    nativeAdContainer.addView(adView);
                    updateNativeContainerVisibility();
                })
                .withAdListener(new AdListener() {
                    @Override
                    public void onAdFailedToLoad(@NonNull LoadAdError loadAdError) {
                        isLoadingNative = false;
                        if (isDestroyed) return;
                        updateNativeContainerVisibility();
                        nativeRetryCount++;
                        mainHandler.postDelayed(nativeRetryRunnable, computeBackoffMs(nativeRetryCount - 1));
                    }
                })
                .withNativeAdOptions(adOptions)
                .build();

        adLoader.loadAd(buildAdRequest());
    }

    private void populateNativeAdView(@NonNull NativeAd nativeAd, @NonNull NativeAdView adView) {
        TextView headlineView = adView.findViewById(R.id.ad_headline);
        TextView bodyView = adView.findViewById(R.id.ad_body);
        TextView advertiserView = adView.findViewById(R.id.ad_advertiser);
        Button ctaView = adView.findViewById(R.id.ad_call_to_action);
        ImageView iconView = adView.findViewById(R.id.ad_app_icon);
        MediaView mediaView = adView.findViewById(R.id.ad_media);

        adView.setHeadlineView(headlineView);
        adView.setBodyView(bodyView);
        adView.setAdvertiserView(advertiserView);
        adView.setCallToActionView(ctaView);
        adView.setIconView(iconView);
        adView.setMediaView(mediaView);

        headlineView.setText(nativeAd.getHeadline());

        if (nativeAd.getMediaContent() != null) {
            mediaView.setVisibility(View.VISIBLE);
            mediaView.setMediaContent(nativeAd.getMediaContent());
        } else {
            mediaView.setVisibility(View.GONE);
        }

        if (nativeAd.getBody() != null && !nativeAd.getBody().isEmpty()) {
            bodyView.setVisibility(View.VISIBLE);
            bodyView.setText(nativeAd.getBody());
        } else {
            bodyView.setVisibility(View.GONE);
        }

        if (nativeAd.getCallToAction() != null && !nativeAd.getCallToAction().isEmpty()) {
            ctaView.setVisibility(View.VISIBLE);
            ctaView.setText(nativeAd.getCallToAction());
        } else {
            ctaView.setVisibility(View.INVISIBLE);
        }

        NativeAd.Image icon = nativeAd.getIcon();
        if (icon != null && icon.getDrawable() != null) {
            iconView.setVisibility(View.VISIBLE);
            iconView.setImageDrawable(icon.getDrawable());
        } else {
            iconView.setVisibility(View.GONE);
        }

        if (nativeAd.getAdvertiser() != null && !nativeAd.getAdvertiser().isEmpty()) {
            advertiserView.setVisibility(View.VISIBLE);
            advertiserView.setText(nativeAd.getAdvertiser());
        } else {
            advertiserView.setVisibility(View.GONE);
        }

        adView.setNativeAd(nativeAd);
    }

    // =========================================================================
    // 3. INTERSTITIAL AD (TRANSISI ANTAR-SESI DENGAN COOLDOWN AMAN)
    // =========================================================================
    public void loadInterstitialAd() {
        if (isDestroyed || !isSdkInitialized || isLoadingInterstitial || interstitialAd != null || isOffline || !canRequestAds()) {
            return;
        }

        isLoadingInterstitial = true;
        mainHandler.removeCallbacks(interstitialRetryRunnable);

        InterstitialAd.load(
                activity,
                AD_UNIT_INTERSTITIAL,
                buildAdRequest(),
                new InterstitialAdLoadCallback() {
                    @Override
                    public void onAdLoaded(@NonNull InterstitialAd ad) {
                        isLoadingInterstitial = false;
                        if (isDestroyed) return;
                        interstitialAd = ad;
                        interstitialRetryCount = 0;
                    }

                    @Override
                    public void onAdFailedToLoad(@NonNull LoadAdError loadAdError) {
                        isLoadingInterstitial = false;
                        interstitialAd = null;
                        if (isDestroyed) return;
                        interstitialRetryCount++;
                        mainHandler.postDelayed(interstitialRetryRunnable, computeBackoffMs(interstitialRetryCount - 1));
                    }
                }
        );
    }

    public void showInterstitialAd(@NonNull String placement) {
        mainHandler.post(() -> {
            long now = SystemClock.elapsedRealtime();
            boolean inCooldown = lastInterstitialDismissMs > 0
                    && (now - lastInterstitialDismissMs) < INTERSTITIAL_COOLDOWN_MS;

            if (isDestroyed
                    || activity.isFinishing()
                    || activity.isDestroyed()
                    || !isActivityResumed
                    || isShowingFullScreenAd
                    || isConsentFormShowing
                    || isOffline
                    || inCooldown
                    || interstitialAd == null) {
                evaluateJs("if(window.onAdClosed){window.onAdClosed();}");
                if (interstitialAd == null) loadInterstitialAd();
                return;
            }

            interstitialAd.setFullScreenContentCallback(new FullScreenContentCallback() {
                @Override
                public void onAdShowedFullScreenContent() {
                    isShowingFullScreenAd = true;
                    updateNativeContainerVisibility();
                    evaluateJs("if(window.onAdOpened){window.onAdOpened();}");
                }

                @Override
                public void onAdDismissedFullScreenContent() {
                    isShowingFullScreenAd = false;
                    interstitialAd = null;
                    long dismissedAt = SystemClock.elapsedRealtime();
                    lastInterstitialDismissMs = dismissedAt;
                    lastFullScreenAdDismissMs = dismissedAt;
                    updateNativeContainerVisibility();
                    evaluateJs("if(window.onAdClosed){window.onAdClosed();}");
                    loadInterstitialAd();
                }

                @Override
                public void onAdFailedToShowFullScreenContent(@NonNull AdError adError) {
                    isShowingFullScreenAd = false;
                    interstitialAd = null;
                    updateNativeContainerVisibility();
                    evaluateJs("if(window.onAdClosed){window.onAdClosed();}");
                    loadInterstitialAd();
                }
            });

            interstitialAd.show(activity);
        });
    }

    // =========================================================================
    // LIFECYCLE & UTILITAS
    // =========================================================================
    public void onResume() {
        isActivityResumed = true;
    }

    public void onPause() {
        isActivityResumed = false;
    }

    public void onDestroy() {
        isDestroyed = true;
        mainHandler.removeCallbacksAndMessages(null);
        ProcessLifecycleOwner.get().getLifecycle().removeObserver(this);
        appOpenAd = null;
        interstitialAd = null;
        if (currentNativeAd != null) {
            currentNativeAd.destroy();
            currentNativeAd = null;
        }
        nativeAdContainer.removeAllViews();
    }

    private void evaluateJs(@NonNull String script) {
        mainHandler.post(() -> {
            if (!isDestroyed && !activity.isFinishing() && !activity.isDestroyed() && webView != null) {
                webView.evaluateJavascript(script, null);
            }
        });
    }
}

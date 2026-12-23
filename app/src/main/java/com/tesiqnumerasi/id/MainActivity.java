package com.tesiqnumerasi.id;

import android.annotation.SuppressLint;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.SystemBarStyle;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import java.util.Locale;

public class MainActivity extends AppCompatActivity {

    private static final String SITE_URL = "https://tesiqnumerasi.blogspot.com/?m=1";
    private static final String PRIMARY_HOST = "tesiqnumerasi.blogspot.com";
    private static final String SECONDARY_HOST = "tesiqnumerasi.blogspot.co.id";

    private static final String OFFLINE_HTML =
            "<!DOCTYPE html><html lang='id'><head><meta charset='UTF-8'>"
            + "<meta name='viewport' content='width=device-width,initial-scale=1.0'>"
            + "<style>"
            + "body{margin:0;height:100vh;display:flex;align-items:center;justify-content:center;"
            + "background:#F0F9FF;font-family:sans-serif;color:#0F172A;text-align:center;padding:24px;box-sizing:border-box;}"
            + ".card{background:#fff;border:1px solid #CBD5E1;border-radius:16px;padding:28px 22px;max-width:320px;width:100%;}"
            + "h2{margin:14px 0 8px;font-size:18px;}"
            + "p{margin:0 0 20px;font-size:14px;color:#475569;line-height:1.5;}"
            + "button{background:#0284C7;color:#fff;border:none;border-radius:10px;padding:12px 24px;"
            + "font-size:14px;font-weight:700;cursor:pointer;width:100%;}"
            + "</style></head><body><div class='card'>"
            + "<svg width='52' height='52' viewBox='0 0 24 24' fill='none' stroke='#0284C7' stroke-width='2' stroke-linecap='round' stroke-linejoin='round'>"
            + "<line x1='1' y1='1' x2='23' y2='23'/>"
            + "<path d='M16.72 11.06A10.94 10.94 0 0 1 19 12.55'/>"
            + "<path d='M5 12.55a10.94 10.94 0 0 1 5.17-2.39'/>"
            + "<path d='M10.71 5.05A16 16 0 0 1 22.56 9'/>"
            + "<path d='M1.42 9a15.91 15.91 0 0 1 4.7-2.88'/>"
            + "<path d='M8.53 16.11a6 6 0 0 1 6.95 0'/>"
            + "<line x1='12' y1='20' x2='12.01' y2='20'/></svg>"
            + "<h2>Koneksi Terputus</h2>"
            + "<p>Pastikan data seluler atau Wi-Fi aktif lalu coba muat ulang Tes IQ Numerasi.</p>"
            + "<button onclick=\"if(window.AndroidApp&&AndroidApp.retryLoad){AndroidApp.retryLoad();}\">Coba Lagi</button>"
            + "</div></body></html>";

    private WebView webView;
    private ProgressBar webviewProgress;
    private View splashOverlay;
    private AdManager adManager;

    private volatile boolean isInGameSession = false;
    private volatile boolean isShowingOfflinePage = false;
    private boolean splashHidden = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        int bgColor = Color.parseColor("#F0F9FF");
        EdgeToEdge.enable(
                this,
                SystemBarStyle.light(bgColor, bgColor),
                SystemBarStyle.light(bgColor, bgColor)
        );

        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_main);

        LinearLayout rootContainer = findViewById(R.id.root_container);
        applyWindowInsets(rootContainer);

        webView = findViewById(R.id.game_webview);
        webviewProgress = findViewById(R.id.webview_progress);
        splashOverlay = findViewById(R.id.splash_overlay);
        FrameLayout nativeAdContainer = findViewById(R.id.native_ad_container);
        View nativeAdDivider = findViewById(R.id.native_ad_divider);

        adManager = new AdManager(
                this,
                webView,
                nativeAdContainer,
                nativeAdDivider,
                this::hideSplashOverlay
        );

        setupWebView();
        setupBackNavigation();

        if (savedInstanceState != null && isNetworkAvailable()) {
            webView.restoreState(savedInstanceState);
            adManager.onContentReady();
        } else {
            loadMainSite();
        }
    }

    private void applyWindowInsets(@NonNull View rootContainer) {
        ViewCompat.setOnApplyWindowInsetsListener(rootContainer, (view, windowInsets) -> {
            Insets insets = windowInsets.getInsets(
                    WindowInsetsCompat.Type.systemBars()
                            | WindowInsetsCompat.Type.displayCutout()
                            | WindowInsetsCompat.Type.ime()
            );
            view.setPadding(insets.left, insets.top, insets.right, insets.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
    }

    private void hideSplashOverlay() {
        if (splashHidden || splashOverlay == null || isFinishing() || isDestroyed()) return;
        splashHidden = true;
        splashOverlay.animate()
                .alpha(0f)
                .setDuration(220)
                .withEndAction(() -> {
                    if (splashOverlay != null) {
                        splashOverlay.setVisibility(View.GONE);
                    }
                })
                .start();
    }

    private void loadMainSite() {
        if (webView == null || isFinishing() || isDestroyed()) return;
        if (isNetworkAvailable()) {
            isShowingOfflinePage = false;
            adManager.onNetworkRestored();
            webView.loadUrl(SITE_URL);
        } else {
            showOfflinePage();
        }
    }

    private void showOfflinePage() {
        if (webView == null || isFinishing() || isDestroyed()) return;
        isShowingOfflinePage = true;
        isInGameSession = false;
        adManager.setOffline(true);
        adManager.completeColdStart();
        webviewProgress.setVisibility(View.GONE);
        webView.loadDataWithBaseURL(null, OFFLINE_HTML, "text/html", "UTF-8", null);
    }

    private boolean isNetworkAvailable() {
        ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) return false;
        Network activeNetwork = cm.getActiveNetwork();
        if (activeNetwork == null) return false;
        NetworkCapabilities caps = cm.getNetworkCapabilities(activeNetwork);
        return caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
    }

    private boolean isInternalHost(@NonNull String rawHost) {
        String host = rawHost.toLowerCase(Locale.US);
        return host.equals(PRIMARY_HOST)
                || host.equals(SECONDARY_HOST)
                || host.equals("script.google.com")
                || host.endsWith(".script.google.com")
                || host.equals("script.googleusercontent.com")
                || host.endsWith(".googleusercontent.com")
                || host.equals("www.blogger.com");
    }

    private void openExternalUri(@NonNull Uri uri) {
        try {
            if (adManager != null) adManager.suppressNextAppOpen();
            Intent intent = new Intent(Intent.ACTION_VIEW, uri);
            startActivity(intent);
        } catch (ActivityNotFoundException ignored) {
            // Tidak ada aplikasi browser/penangan untuk skema ini
        }
    }

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    private void setupWebView() {
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setSupportZoom(false);
        settings.setBuiltInZoomControls(false);
        settings.setDisplayZoomControls(false);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            settings.setSafeBrowsingEnabled(true);
        }

        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true);

        webView.setBackgroundColor(Color.parseColor("#F0F9FF"));
        webView.setOverScrollMode(View.OVER_SCROLL_NEVER);

        WebAppAdMobInterface jsBridge = new WebAppAdMobInterface();
        webView.addJavascriptInterface(jsBridge, "AndroidAdMob");
        webView.addJavascriptInterface(jsBridge, "AndroidApp");

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                if (webviewProgress == null || isShowingOfflinePage) return;
                if (newProgress >= 100) {
                    webviewProgress.setVisibility(View.GONE);
                } else {
                    webviewProgress.setVisibility(View.VISIBLE);
                    webviewProgress.setProgress(newProgress);
                }
            }
        });

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if (uri == null || uri.getScheme() == null) return true;

                String scheme = uri.getScheme().toLowerCase(Locale.US);
                String host = uri.getHost();

                if (("https".equals(scheme) || "http".equals(scheme))
                        && host != null
                        && isInternalHost(host)) {
                    return false;
                }

                // Tautan eksternal (Kebijakan Privasi, WhatsApp, email, dll.) dibuka di luar WebView
                openExternalUri(uri);
                return true;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                if (!isShowingOfflinePage && url != null && url.startsWith("https://")) {
                    adManager.onContentReady();
                }
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                super.onReceivedError(view, request, error);
                if (request != null && request.isForMainFrame() && !isShowingOfflinePage) {
                    showOfflinePage();
                }
            }

            @Override
            public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse errorResponse) {
                super.onReceivedHttpError(view, request, errorResponse);
                if (request != null
                        && request.isForMainFrame()
                        && errorResponse != null
                        && errorResponse.getStatusCode() >= 500
                        && !isShowingOfflinePage) {
                    showOfflinePage();
                }
            }

            @Override
            public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                // Cegah crash fatal saat sistem membunuh renderer WebView di HP RAM kecil
                if (view != null) {
                    ViewGroup parent = (ViewGroup) view.getParent();
                    if (parent != null) parent.removeView(view);
                    view.destroy();
                }
                webView = null;
                if (!isFinishing() && !isDestroyed()) {
                    recreate();
                }
                return true;
            }
        });
    }

    private void setupBackNavigation() {
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (isInGameSession && !isShowingOfflinePage && webView != null) {
                    webView.evaluateJavascript(
                            "if(typeof confirmQuitLevel==='function'){confirmQuitLevel();}",
                            null
                    );
                } else if (!isShowingOfflinePage && webView != null && webView.canGoBack()) {
                    webView.goBack();
                } else {
                    finish();
                }
            }
        });
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (webView != null && !isShowingOfflinePage) {
            webView.saveState(outState);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (webView != null) webView.onResume();
        if (adManager != null) adManager.onResume();
    }

    @Override
    protected void onPause() {
        if (adManager != null) adManager.onPause();
        if (webView != null) webView.onPause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (adManager != null) {
            adManager.onDestroy();
            adManager = null;
        }
        if (webView != null) {
            ViewGroup parent = (ViewGroup) webView.getParent();
            if (parent != null) parent.removeView(webView);
            webView.stopLoading();
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }

    /**
     * Jembatan JavaScript khusus untuk App Open (otomatis), Native, dan Interstitial.
     */
    private class WebAppAdMobInterface {

        @JavascriptInterface
        public void onGameContentReady() {
            if (adManager != null) adManager.onContentReady();
        }

        @JavascriptInterface
        public void onContentLoaded() {
            if (adManager != null) adManager.onContentReady();
        }

        @JavascriptInterface
        public void setGameplayState(boolean active) {
            isInGameSession = active;
            if (adManager != null) adManager.setGameplayActive(active);
        }

        @JavascriptInterface
        public void setNativeAdVisible(boolean visible) {
            if (adManager != null) adManager.setNativeAdVisible(visible);
        }

        @JavascriptInterface
        public void showInterstitial(String placement) {
            if (adManager != null) {
                adManager.showInterstitialAd(placement != null ? placement : "level_transition");
            }
        }

        @JavascriptInterface
        public void panggilIklanInterstisial() {
            if (adManager != null) {
                adManager.showInterstitialAd("level_transition");
            }
        }

        // Stub kompatibilitas bila skrip lama Blogspot masih memanggil fungsi banner
        @JavascriptInterface
        public int getBannerHeightPx() {
            return 0;
        }

        @JavascriptInterface
        public boolean isPrivacyOptionsRequired() {
            return adManager != null && adManager.isPrivacyOptionsRequired();
        }

        @JavascriptInterface
        public void showPrivacyOptionsForm() {
            if (adManager != null) adManager.showPrivacyOptionsForm();
        }

        @JavascriptInterface
        public void openExternalUrl(String url) {
            if (url == null || url.isEmpty()) return;
            Uri uri = Uri.parse(url);
            if ("https".equalsIgnoreCase(uri.getScheme())) {
                runOnUiThread(() -> openExternalUri(uri));
            }
        }

        @JavascriptInterface
        public void retryLoad() {
            runOnUiThread(MainActivity.this::loadMainSite);
        }

        @JavascriptInterface
        public void onNativeAdClicked() {
            // Pelacakan klik ditangani otomatis oleh NativeAdView SDK
        }

        @JavascriptInterface
        public void onScoreUpdated(String jsonPayload) {
            // Hook opsional untuk penyimpanan skor tambahan
        }
    }
}

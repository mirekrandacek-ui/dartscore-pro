package com.randis2288.dartscorepro;

import android.app.Activity;
import android.content.Intent;
import android.content.IntentSender;
import android.content.pm.ApplicationInfo;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;

import com.android.billingclient.api.AcknowledgePurchaseParams;
import com.android.billingclient.api.BillingClient;
import com.android.billingclient.api.BillingClientStateListener;
import com.android.billingclient.api.BillingFlowParams;
import com.android.billingclient.api.BillingResult;
import com.android.billingclient.api.ProductDetails;
import com.android.billingclient.api.ProductDetailsResponseListener;
import com.android.billingclient.api.Purchase;
import com.android.billingclient.api.PendingPurchasesParams;
import com.android.billingclient.api.PurchasesUpdatedListener;
import com.android.billingclient.api.QueryProductDetailsParams;
import com.android.billingclient.api.QueryProductDetailsResult;
import com.android.billingclient.api.QueryPurchasesParams;

import com.google.android.gms.ads.AdListener;
import com.google.android.gms.ads.AdRequest;
import com.google.android.gms.ads.AdSize;
import com.google.android.gms.ads.AdView;
import com.google.android.gms.ads.LoadAdError;

import com.google.android.ump.ConsentInformation;
import com.google.android.ump.ConsentRequestParameters;
import com.google.android.ump.UserMessagingPlatform;

import com.google.android.play.core.appupdate.AppUpdateInfo;
import com.google.android.play.core.appupdate.AppUpdateManager;
import com.google.android.play.core.appupdate.AppUpdateManagerFactory;
import com.google.android.play.core.appupdate.AppUpdateOptions;
import com.google.android.play.core.review.ReviewInfo;
import com.google.android.play.core.review.ReviewManager;
import com.google.android.play.core.review.ReviewManagerFactory;
import com.google.android.play.core.install.InstallStateUpdatedListener;
import com.google.android.play.core.install.model.AppUpdateType;
import com.google.android.play.core.install.model.InstallStatus;
import com.google.android.play.core.install.model.UpdateAvailability;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public class MainWebViewActivity extends Activity implements PurchasesUpdatedListener {
    private static final String START_URL = "https://dartscore-pro.vercel.app/";
    private static final long KEY_HAPTIC_DURATION_MS = 12L;
    private static final String PREMIUM_PRODUCT_ID = "premium_unlock";

    private static final String PROD_BANNER_ID = "ca-app-pub-9232105399279318/2746750399";
    private static final String TEST_BANNER_ID = "ca-app-pub-3940256099942544/6300978111";

    private static final int IN_APP_UPDATE_REQUEST_CODE = 610;
    private static final int TTS_INSTALL_REQUEST_CODE = 611;

    // Production behavior: Premium remains ad-free.
    private static final boolean FORCE_FREE_BANNER_TEST = false;

    private WebView webView;
    private FrameLayout root;
    private FrameLayout adHost;
    private AdView adView;
    private boolean bannerLoaded = false;
    private int bannerHeightPx = 0;
    private int leftSystemInsetPx = 0;
    private int topSystemInsetPx = 0;
    private int rightSystemInsetPx = 0;
    private int bottomSystemInsetPx = 0;

    private TextToSpeech textToSpeech;
    private boolean ttsReady = false;
    private String pendingSpeechText;
    private String pendingSpeechLang;
    private String activeSpeechLanguageTag;
    private String lastTtsInstallPromptLanguageTag;

    private BillingClient billingClient;
    private boolean billingConnecting = false;
    private final List<Runnable> pendingBillingActions = new ArrayList<>();
    private ProductDetails premiumProductDetails;

    private AppUpdateManager appUpdateManager;
    private InstallStateUpdatedListener updateInstallListener;
    private boolean updateFlowStarted = false;
    private boolean inAppReviewInProgress = false;

    private ConsentInformation consentInformation;
    private boolean adsReady = false;
    private boolean currentPremiumState = false;
    private boolean premiumStateKnown = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Android 15/16: keep content out of cutouts and system controls.
        // Do not alter the transient ConsentLauncher: v99 startup regressed there.
        WindowCompat.enableEdgeToEdge(getWindow());
        WindowInsetsControllerCompat insetsController =
            WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        insetsController.setAppearanceLightStatusBars(false);
        insetsController.setAppearanceLightNavigationBars(false);

        root = new FrameLayout(this);
        root.setBackgroundColor(Color.rgb(17, 24, 39));

        webView = new WebView(this);
        // Only explicitly enabled DartScore haptics may vibrate.
        webView.setHapticFeedbackEnabled(false);
        webView.setBackgroundColor(Color.TRANSPARENT);

        adHost = new FrameLayout(this);
        adHost.setBackgroundColor(Color.TRANSPARENT);
        adHost.setVisibility(View.GONE);

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);

        webView.addJavascriptInterface(new DartScoreBridge(), "DartScoreAndroid");

        initTextToSpeech();

        webView.setWebViewClient(new OfflineWebViewClient(
            this,
            this::handleUrl,
            (view, url) -> {
                injectWebFixes(view);
                view.postDelayed(() -> injectWebFixes(view), 1000);
                view.postDelayed(() -> injectWebFixes(view), 3000);
            }
        ));

        root.addView(
            webView,
            new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        );

        root.addView(
            adHost,
            new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            )
        );
        adHost.bringToFront();

        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets safeInsets = insets.getInsets(
                WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout()
            );
            Insets mandatoryGestures = insets.getInsets(
                WindowInsetsCompat.Type.mandatorySystemGestures()
            );
            leftSystemInsetPx = safeInsets.left;
            topSystemInsetPx = safeInsets.top;
            rightSystemInsetPx = safeInsets.right;
            bottomSystemInsetPx = Math.max(safeInsets.bottom, mandatoryGestures.bottom);
            updateBannerLayout();
            return insets;
        });

        setContentView(root);
        ViewCompat.requestApplyInsets(root);

        initInAppUpdate();
        initConsentAndAds();
        initBilling();
        // Keep ads suppressed until Play Billing has resolved Premium ownership.
        // The web layer may safely promote the state to Premium earlier, but a
        // temporary/free-looking web state must never trigger a banner request.
        applyBannerState();
        webView.loadUrl(START_URL);
    }

    private void injectWebFixes(WebView view) {
        view.evaluateJavascript(
            "(function(){try{" +
            "var all=[].slice.call(document.querySelectorAll('body *'));" +
            "all.forEach(function(e){" +
            "var s=getComputedStyle(e);" +
            "var r=e.getBoundingClientRect();" +
            "var bottom=parseFloat(s.bottom)||0;" +
            "var h=r.height||0;" +
            "if((s.position==='fixed'||s.position==='sticky')&&r.top>window.innerHeight/2&&bottom<120&&h>20&&h<240){" +
            "if(!String(e.className).includes('toast')){" +
            "e.style.setProperty('display','none','important');" +
            "e.style.setProperty('height','0','important');" +
            "e.style.setProperty('min-height','0','important');" +
            "e.style.setProperty('padding','0','important');" +
            "e.style.setProperty('margin','0','important');" +
            "}" +
            "}" +
            "});" +
            "document.documentElement.style.setProperty('--sab','0px');" +
            "document.body.style.setProperty('padding-bottom','0','important');" +
            "var css='.toast{bottom:90px!important;}';" +
            "var st=document.getElementById('native-admob-toast-offset');" +
            "if(!st){st=document.createElement('style');st.id='native-admob-toast-offset';st.textContent=css;document.head.appendChild(st);}" +
            "if(window.DartScoreAndroid&&window.DartScoreAndroid.isPrivacyOptionsRequired&&window.DartScoreAndroid.isPrivacyOptionsRequired()){" +
            "var nav=document.querySelector('.webPublisherLinks');" +
            "if(nav&&!document.getElementById('native-privacy-options')){" +
            "var a=document.createElement('a');a.id='native-privacy-options';a.href='#';" +
            "var l=(document.documentElement.lang||navigator.language||'en').toLowerCase();" +
            "var labels={cs:'Nastavení soukromí',de:'Datenschutzeinstellungen',es:'Opciones de privacidad',nl:'Privacykeuzes',ru:'Настройки конфиденциальности',zh:'隐私选项',en:'Privacy choices'};" +
            "a.textContent=labels[l.slice(0,2)]||labels.en;" +
            "a.addEventListener('click',function(ev){ev.preventDefault();window.DartScoreAndroid.showPrivacyOptions();});" +
            "nav.appendChild(a);" +
            "}" +
            "}else{var p=document.getElementById('native-privacy-options');if(p)p.remove();}" +
            "if(!window.__dspNativeBillingHook){" +
            "window.__dspNativeBillingHook=true;" +
            "document.addEventListener('click',function(ev){" +
            "var b=ev.target&&ev.target.closest?ev.target.closest('button'):null;" +
            "if(!b||!window.DartScoreAndroid)return;" +
            "var txt=(b.innerText||b.textContent||'').toLowerCase();" +
            "var isRestore=txt.indexOf('obnov')>=0||txt.indexOf('restore')>=0;" +
            "var isBuy=txt.indexOf('aktivuj')>=0||txt.indexOf('activate')>=0||txt.indexOf('odemknout')>=0||txt.indexOf('unlock')>=0||txt.indexOf('koupit')>=0||txt.indexOf('buy')>=0||txt.indexOf('freischalten')>=0||txt.indexOf('activar')>=0||txt.indexOf('activeren')>=0||txt.indexOf('актив')>=0||txt.indexOf('解锁')>=0||txt.indexOf('激活')>=0;" +
            "if(isRestore||isBuy){" +
            "ev.preventDefault();ev.stopImmediatePropagation();" +
            "if(isRestore){window.DartScoreAndroid.restorePremium();}" +
            "else{window.DartScoreAndroid.buyPremium();}" +
            "}" +
            "},true);" +
            "}" +
            "}catch(e){}})();",
            null
        );
    }

    private boolean handleUrl(Uri uri) {
        if (uri == null) return false;

        String scheme = uri.getScheme();
        String host = uri.getHost();

        if ("dartscorepro".equals(scheme) && "show-interstitial".equals(host)) {
            // Always launch the ad inside this app's existing task, not via an
            // implicit VIEW intent that could change task or browser history.
            startActivity(new Intent(this, AdMobInterstitialActivity.class).setData(uri));
            return true;
        }

        if ("dartscorepro".equals(scheme)) {
            // Analytics and ad-cadence links must stay inside this installation.
            // A side-by-side UI TEST otherwise opens the system app chooser.
            startActivity(new Intent(Intent.ACTION_VIEW, uri).setPackage(getPackageName()));
            return true;
        }

        if ("https".equals(scheme) && "dartscore-pro.vercel.app".equals(host)) {
            return false;
        }

        if ("http".equals(scheme) || "https".equals(scheme)) {
            startActivity(new Intent(Intent.ACTION_VIEW, uri));
            return true;
        }

        return false;
    }

    private void setPremiumState(boolean isPremium) {
        // A positive Premium signal is always safe to honor immediately.
        // A negative signal from the web is only authoritative after native
        // Play Billing has completed its ownership check.
        if (isPremium) {
            currentPremiumState = true;
            premiumStateKnown = true;
        } else if (premiumStateKnown) {
            currentPremiumState = false;
        }

        applyBannerState();
    }

    private void resolvePremiumState(boolean isPremium) {
        currentPremiumState = isPremium;
        premiumStateKnown = true;
        applyBannerState();
    }

    private void applyBannerState() {
        boolean premiumBlocksAds = !FORCE_FREE_BANNER_TEST && currentPremiumState;

        if (!premiumStateKnown || premiumBlocksAds || !adsReady) {
            adHost.setVisibility(View.GONE);
            bannerHeightPx = 0;
            updateBannerLayout();

            if (premiumBlocksAds && adView != null) {
                adView.destroy();
                adView = null;
                bannerLoaded = false;
                adHost.removeAllViews();
            }
            return;
        }

        // Keep the banner host collapsed until an ad actually loads.
        // This prevents an empty grey bar when there is no fill or mediation fails.
        adHost.setVisibility(View.GONE);
        updateBannerLayout();

        if (!bannerLoaded) {
            bannerLoaded = true;
            adHost.post(this::loadBanner);
        }
    }

    private void loadBanner() {
        if (!premiumStateKnown
            || (!FORCE_FREE_BANNER_TEST && currentPremiumState)
            || !adsReady) {
            bannerLoaded = false;
            return;
        }
        int windowWidthPx = root != null && root.getWidth() > 0
            ? root.getWidth() : getResources().getDisplayMetrics().widthPixels;
        int safeWidthPx = Math.max(1, windowWidthPx - leftSystemInsetPx - rightSystemInsetPx);
        float density = getResources().getDisplayMetrics().density;
        int adWidthDp = Math.max(1, (int) (safeWidthPx / density));

        AdSize adSize = AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(
            this,
            adWidthDp
        );

        int adHeightPx = adSize.getHeightInPixels(this);
        bannerHeightPx = adHeightPx;
        updateBannerLayout();

        adView = new AdView(this);
        adView.setAdSize(adSize);

        boolean isDebug =
            (getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
        adView.setAdUnitId(isDebug ? TEST_BANNER_ID : PROD_BANNER_ID);

        adView.setAdListener(new AdListener() {
            @Override
            public void onAdLoaded() {
                if (!premiumStateKnown
                    || (!FORCE_FREE_BANNER_TEST && currentPremiumState)
                    || !adsReady) {
                    adHost.setVisibility(View.GONE);
                    bannerHeightPx = 0;
                    updateBannerLayout();
                    if (adView != null) {
                        adView.destroy();
                        adView = null;
                    }
                    bannerLoaded = false;
                    return;
                }

                adHost.setVisibility(View.VISIBLE);
                updateBannerLayout();
            }

            @Override
            public void onAdFailedToLoad(LoadAdError adError) {
                adHost.setVisibility(View.GONE);
                bannerHeightPx = 0;
                updateBannerLayout();
                bannerLoaded = false;
            }
        });

        adHost.removeAllViews();
        adHost.addView(
            adView,
            new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                adHeightPx,
                Gravity.CENTER
            )
        );

        adView.loadAd(new AdRequest.Builder().build());
    }

    private void updateBannerLayout() {
        if (root == null || webView == null || adHost == null) return;

        int visibleBannerHeight =
            adHost.getVisibility() == View.VISIBLE ? bannerHeightPx : 0;

        FrameLayout.LayoutParams hostParams = new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            visibleBannerHeight > 0
                ? visibleBannerHeight
                : FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM
        );
        hostParams.leftMargin = leftSystemInsetPx;
        hostParams.rightMargin = rightSystemInsetPx;
        hostParams.bottomMargin = bottomSystemInsetPx;
        adHost.setLayoutParams(hostParams);

        FrameLayout.LayoutParams webParams =
            (FrameLayout.LayoutParams) webView.getLayoutParams();
        webParams.leftMargin = leftSystemInsetPx;
        webParams.topMargin = topSystemInsetPx;
        webParams.rightMargin = rightSystemInsetPx;
        webParams.bottomMargin = visibleBannerHeight + bottomSystemInsetPx;
        webView.setLayoutParams(webParams);
    }


    private void initConsentAndAds() {
        consentInformation = UserMessagingPlatform.getConsentInformation(this);

        // Started without the consent launcher (for example after process death):
        // keep Firebase off until the consent flow below has finished.
        if (!UnifiedConsent.isArmed()) {
            UnifiedConsent.block(this);
        }

        ConsentRequestParameters params =
            new ConsentRequestParameters.Builder().build();

        // Google recommends refreshing consent information on every app launch.
        consentInformation.requestConsentInfoUpdate(
            this,
            params,
            () -> {
                refreshPrivacyOptionsEntryPoint();

                // Cached valid consent can already allow requests at this point.
                initializeAdsIfAllowed();

                UserMessagingPlatform.loadAndShowConsentFormIfRequired(
                    this,
                    formError -> {
                        refreshPrivacyOptionsEntryPoint();
                        UnifiedConsent.arm(this);

                        if (formError != null && !consentInformation.canRequestAds()) {
                            nativeToast(
                                "Souhlas pro reklamy se nepodařilo načíst: " +
                                formError.getMessage()
                            );
                        }

                        initializeAdsIfAllowed();
                    }
                );
            },
            requestConsentError -> {
                refreshPrivacyOptionsEntryPoint();
                UnifiedConsent.arm(this);

                // If a previous consent decision is still valid, ads may continue.
                initializeAdsIfAllowed();

                if (!consentInformation.canRequestAds()) {
                    nativeToast(
                        "Reklamy čekají na souhlas: " +
                        requestConsentError.getMessage()
                    );
                }
            }
        );

        // After requestConsentInfoUpdate() has been called, cached valid consent
        // may already permit ads and avoids unnecessary startup latency.
        initializeAdsIfAllowed();
    }

    private void initializeAdsIfAllowed() {
        if (consentInformation == null || !consentInformation.canRequestAds()) {
            return;
        }

        Application application = (Application) getApplication();
        application.initializeMobileAdsAfterConsent(
            () -> runOnUiThread(() -> {
                adsReady = true;
                setPremiumState(currentPremiumState);
            })
        );
    }

    private void refreshPrivacyOptionsEntryPoint() {
        if (webView == null) return;
        webView.post(() -> injectWebFixes(webView));
    }

    private boolean isPrivacyOptionsRequired() {
        return consentInformation != null
            && consentInformation.getPrivacyOptionsRequirementStatus()
                == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED;
    }

    private void showPrivacyOptionsNative() {
        if (consentInformation == null) return;

        // No Firebase collection while the user changes the choice.
        UnifiedConsent.block(this);
        UserMessagingPlatform.showPrivacyOptionsForm(
            this,
            formError -> {
                refreshPrivacyOptionsEntryPoint();
                UnifiedConsent.arm(this);

                if (formError != null) {
                    nativeToast(
                        "Nastavení soukromí nejde otevřít: " +
                        formError.getMessage()
                    );
                }

                if (consentInformation.canRequestAds()) {
                    initializeAdsIfAllowed();
                } else {
                    adsReady = false;
                    bannerLoaded = false;
                    bannerHeightPx = 0;

                    if (adView != null) {
                        adView.destroy();
                        adView = null;
                    }

                    adHost.removeAllViews();
                    adHost.setVisibility(View.GONE);
                    updateBannerLayout();
                }
            }
        );
    }

    private void logAnalyticsEventInternal(String encodedQuery) {
        if (encodedQuery == null || encodedQuery.length() > 512 || isFinishing() || isDestroyed()) return;
        try {
            // Fixed list of events and values; nothing is logged without consent.
            Uri uri = Uri.parse("dartscorepro://analytics?" + encodedQuery);
            AnalyticsReporting.logFromUri(this, uri);
        } catch (RuntimeException e) {
            Log.w("DartScoreAdMob", "Rejected malformed Analytics event.", e);
        }
    }

    private void requestInterstitialEventInternal(String encodedQuery) {
        // JavaScript interfaces run off the UI thread. This method is invoked
        // on the UI thread by DartScoreBridge, preserving the game Activity.
        if (currentPremiumState || isFinishing() || isDestroyed()) return;
        if (encodedQuery == null || encodedQuery.length() > 512) return;
        try {
            Uri uri = Uri.parse("dartscorepro://show-interstitial?" + encodedQuery);
            String event = uri.getQueryParameter("ad_event");
            if (!"completed".equals(event) && !"abandoned".equals(event)
                && !"non_x01_start".equals(event)
                && !"non_x01_boundary".equals(event)
                && !"legacy".equals(event)
                && !"legacy_bridge".equals(event)) return;
            startActivity(new Intent(this, AdMobInterstitialActivity.class).setData(uri));
        } catch (RuntimeException e) {
            Log.w("DartScoreAdMob", "Rejected malformed in-app ad event.", e);
        }
    }

    private void showInterstitialInternal() {
        if (currentPremiumState || isFinishing()) {
            return;
        }

        startActivity(
            new Intent(
                MainWebViewActivity.this,
                AdMobInterstitialActivity.class
            ).setData(Uri.parse("dartscorepro://show-interstitial?ad_event=legacy_bridge"))
        );
    }

    private boolean isNonX01Mode(String mode) {
        return "cricket".equals(mode) || "around".equals(mode)
                || "roulette".equals(mode) || "rouletteDouble".equals(mode);
    }

    private void recordNonX01LobbyStartInternal(String mode) {
        if (currentPremiumState || isFinishing() || !isNonX01Mode(mode)) return;
        // Count only: start means the player wants to PLAY, not watch an ad.
        InterstitialCadence.recordNonX01Start(this);
    }

    private void showNonX01AfterGameBoundaryInternal(String mode) {
        if (currentPremiumState || isFinishing() || !isNonX01Mode(mode)) return;
        if (!InterstitialCadence.shouldShowNonX01Boundary(this)) return;

        // Ad screen opens only AFTER Repeat or either Back control.
        // Its own onCreate checks the same threshold and cooldown again.
        Uri uri = new Uri.Builder()
                .scheme("dartscorepro")
                .authority("show-interstitial")
                .appendQueryParameter("ad_event", "non_x01_boundary")
                .appendQueryParameter("mode", mode)
                .build();
        startActivity(new Intent(this, AdMobInterstitialActivity.class).setData(uri));
    }

    private void initInAppUpdate() {
        appUpdateManager = AppUpdateManagerFactory.create(this);
        checkForAppUpdate();
    }

    private void checkForAppUpdate() {
        if (appUpdateManager == null) return;

        appUpdateManager.getAppUpdateInfo()
            .addOnSuccessListener(appUpdateInfo -> {
                int availability = appUpdateInfo.updateAvailability();

                if (availability == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS) {
                    startImmediateUpdate(appUpdateInfo);
                    return;
                }

                if (updateFlowStarted) return;

                if (availability == UpdateAvailability.UPDATE_AVAILABLE
                    && appUpdateInfo.isUpdateTypeAllowed(
                        AppUpdateOptions.defaultOptions(AppUpdateType.IMMEDIATE)
                    )) {
                    startImmediateUpdate(appUpdateInfo);
                }
            });
    }

    private void startImmediateUpdate(AppUpdateInfo appUpdateInfo) {
        try {
            updateFlowStarted = true;

            appUpdateManager.startUpdateFlowForResult(
                appUpdateInfo,
                this,
                AppUpdateOptions.defaultOptions(AppUpdateType.IMMEDIATE),
                IN_APP_UPDATE_REQUEST_CODE
            );
        } catch (IntentSender.SendIntentException e) {
            updateFlowStarted = false;
            nativeToast("Aktualizaci nejde spustit.");
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        checkForAppUpdate();
        UnifiedConsent.refresh(this);
        // Notify the already-running React UI after returning from a native ad.
        // It compares the actual last-shown timestamp; failed/no-fill ads get no thanks.
        if (webView != null) {
            webView.evaluateJavascript(
                "window.dispatchEvent(new Event('dartscore-native-resume'))", null
            );
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == IN_APP_UPDATE_REQUEST_CODE) {
            updateFlowStarted = false;

            if (resultCode != RESULT_OK) {
                nativeToast("Aktualizace nebyla dokončena.");
            }
            return;
        }

        if (requestCode == TTS_INSTALL_REQUEST_CODE) {
            lastTtsInstallPromptLanguageTag = null;
            activeSpeechLanguageTag = null;
            ttsReady = false;

            if (textToSpeech != null) {
                textToSpeech.stop();
                textToSpeech.shutdown();
                textToSpeech = null;
            }

            initTextToSpeech();
        }
    }

    private void initBilling() {
        billingClient = BillingClient.newBuilder(this)
            .setListener(this)
            .enablePendingPurchases(
                PendingPurchasesParams.newBuilder()
                    .enableOneTimeProducts()
                    .build()
            )
            .enableAutoServiceReconnection()
            .build();

        runWhenBillingReady(() -> {
            queryPremiumDetails(null);
            restorePremiumInternal(false);
        });
    }

    private void runWhenBillingReady(Runnable action) {
        if (billingClient == null) return;

        if (billingClient.isReady()) {
            action.run();
            return;
        }

        pendingBillingActions.add(action);

        if (billingConnecting) return;
        billingConnecting = true;

        billingClient.startConnection(new BillingClientStateListener() {
            @Override
            public void onBillingSetupFinished(BillingResult billingResult) {
                billingConnecting = false;

                if (billingResult.getResponseCode() != BillingClient.BillingResponseCode.OK) {
                    nativeToast("Billing není dostupný: " + billingResult.getDebugMessage());
                    pendingBillingActions.clear();
                    return;
                }

                List<Runnable> actions = new ArrayList<>(pendingBillingActions);
                pendingBillingActions.clear();

                for (Runnable pendingAction : actions) {
                    pendingAction.run();
                }
            }

            @Override
            public void onBillingServiceDisconnected() {
                billingConnecting = false;
            }
        });
    }

    private void queryPremiumDetails(Runnable afterLoaded) {
        QueryProductDetailsParams.Product product =
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(PREMIUM_PRODUCT_ID)
                .setProductType(BillingClient.ProductType.INAPP)
                .build();

        QueryProductDetailsParams params =
            QueryProductDetailsParams.newBuilder()
                .setProductList(Collections.singletonList(product))
                .build();

        billingClient.queryProductDetailsAsync(
            params,
            new ProductDetailsResponseListener() {
                @Override
                public void onProductDetailsResponse(
                    BillingResult billingResult,
                    QueryProductDetailsResult queryProductDetailsResult
                ) {
                    if (billingResult.getResponseCode() == BillingClient.BillingResponseCode.OK
                        && queryProductDetailsResult != null
                        && !queryProductDetailsResult.getProductDetailsList().isEmpty()) {

                        premiumProductDetails =
                            queryProductDetailsResult.getProductDetailsList().get(0);

                        if (afterLoaded != null) afterLoaded.run();
                        return;
                    }

                    nativeToast("Premium produkt není dostupný: " + billingResult.getDebugMessage());
                }
            }
        );
    }

    private void launchPremiumPurchase() {
        runWhenBillingReady(() -> checkAlreadyOwned(() -> {
            Runnable startFlow = () -> {
                if (premiumProductDetails == null) {
                    nativeToast("Premium produkt není načtený.");
                    return;
                }

                BillingFlowParams.ProductDetailsParams.Builder detailBuilder =
                    BillingFlowParams.ProductDetailsParams.newBuilder()
                        .setProductDetails(premiumProductDetails);

                List<ProductDetails.OneTimePurchaseOfferDetails> offers =
                    premiumProductDetails.getOneTimePurchaseOfferDetailsList();

                if (offers != null && !offers.isEmpty()) {
                    String offerToken = offers.get(0).getOfferToken();
                    if (offerToken != null && !offerToken.isEmpty()) {
                        detailBuilder.setOfferToken(offerToken);
                    }
                }

                BillingFlowParams flowParams =
                    BillingFlowParams.newBuilder()
                        .setProductDetailsParamsList(
                            Collections.singletonList(detailBuilder.build())
                        )
                        .build();

                BillingResult result =
                    billingClient.launchBillingFlow(MainWebViewActivity.this, flowParams);

                if (result.getResponseCode() != BillingClient.BillingResponseCode.OK) {
                    nativeToast("Nákup nejde spustit: " + result.getDebugMessage());
                }
            };

            if (premiumProductDetails == null) {
                queryPremiumDetails(startFlow);
            } else {
                startFlow.run();
            }
        }));
    }

    private void checkAlreadyOwned(Runnable ifNotOwned) {
        QueryPurchasesParams params =
            QueryPurchasesParams.newBuilder()
                .setProductType(BillingClient.ProductType.INAPP)
                .build();

        billingClient.queryPurchasesAsync(params, (billingResult, purchases) -> {
            if (billingResult.getResponseCode() == BillingClient.BillingResponseCode.OK
                && purchases != null) {
                for (Purchase purchase : purchases) {
                    if (purchase.getProducts().contains(PREMIUM_PRODUCT_ID)
                        && purchase.getPurchaseState() == Purchase.PurchaseState.PURCHASED) {
                        handlePremiumPurchase(purchase, "Premium už vlastníš");
                        return;
                    }
                }
            }

            ifNotOwned.run();
        });
    }

    private void restorePremiumInternal(boolean showMessageIfMissing) {
        runWhenBillingReady(() -> {
            QueryPurchasesParams params =
                QueryPurchasesParams.newBuilder()
                    .setProductType(BillingClient.ProductType.INAPP)
                    .build();

            billingClient.queryPurchasesAsync(params, (billingResult, purchases) -> {
                if (billingResult.getResponseCode() == BillingClient.BillingResponseCode.OK
                    && purchases != null) {
                    for (Purchase purchase : purchases) {
                        if (purchase.getProducts().contains(PREMIUM_PRODUCT_ID)
                            && purchase.getPurchaseState() == Purchase.PurchaseState.PURCHASED) {
                            handlePremiumPurchase(purchase, "Premium obnoveno");
                            return;
                        }
                    }
                }

                if (billingResult.getResponseCode() == BillingClient.BillingResponseCode.OK) {
                    runOnUiThread(() -> resolvePremiumState(false));
                }

                if (showMessageIfMissing) {
                    nativeToast("Premium nákup nebyl nalezen.");
                }
            });
        });
    }

    private void handlePremiumPurchase(Purchase purchase, String message) {
        if (!purchase.getProducts().contains(PREMIUM_PRODUCT_ID)) return;

        if (purchase.getPurchaseState() == Purchase.PurchaseState.PENDING) {
            nativeToast("Nákup čeká na dokončení.");
            return;
        }

        if (purchase.getPurchaseState() != Purchase.PurchaseState.PURCHASED) {
            nativeToast("Nákup není dokončený.");
            return;
        }

        if (!purchase.isAcknowledged()) {
            AcknowledgePurchaseParams acknowledgeParams =
                AcknowledgePurchaseParams.newBuilder()
                    .setPurchaseToken(purchase.getPurchaseToken())
                    .build();

            billingClient.acknowledgePurchase(acknowledgeParams, billingResult -> {
                if (billingResult.getResponseCode() == BillingClient.BillingResponseCode.OK) {
                    grantPremium(message);
                } else {
                    nativeToast("Premium koupeno, ale potvrzení selhalo: "
                        + billingResult.getDebugMessage());
                }
            });
            return;
        }

        grantPremium(message);
    }

    private void grantPremium(String message) {
        runOnUiThread(() -> {
            setPremiumState(true);
            nativeToast(message);

            if (webView != null) {
                webView.evaluateJavascript(
                    "try{localStorage.setItem('premium','true');location.reload();}catch(e){}",
                    null
                );
            }
        });
    }

    /**
     * Automatically requested after meaningful play from the idle lobby.
     * Google Play alone decides whether its review card appears. There is no
     * callback indicating that the user rated the app or even saw the card.
     */
    private void requestInAppReviewNative() {
        if (inAppReviewInProgress || isFinishing() || isDestroyed()) return;
        inAppReviewInProgress = true;
        try {
            ReviewManager manager = ReviewManagerFactory.create(this);
            manager.requestReviewFlow().addOnCompleteListener(this, request -> {
                if (!request.isSuccessful()) {
                    Log.w("DartScoreReview", "In-app review request unavailable", request.getException());
                    inAppReviewInProgress = false;
                    return;
                }
                try {
                    ReviewInfo info = request.getResult();
                    if (webView == null) {
                        inAppReviewInProgress = false;
                        return;
                    }
                    // Preparing ReviewInfo is async; the user may have begun a match.
                    // Never interrupt an active game just because they were idle earlier.
                    webView.evaluateJavascript(
                        "document.visibilityState === 'visible' && !!document.querySelector('.lobbyWrap')",
                        stillIdle -> {
                            if (!"true".equals(stillIdle) || isFinishing() || isDestroyed()) {
                                inAppReviewInProgress = false;
                                return;
                            }
                            try {
                                manager.launchReviewFlow(this, info).addOnCompleteListener(this, finished -> {
                                    // The result does not reveal a rating or even card visibility.
                                    inAppReviewInProgress = false;
                                });
                            } catch (Exception error) {
                                Log.w("DartScoreReview", "Could not launch in-app review", error);
                                inAppReviewInProgress = false;
                            }
                        }
                    );
                } catch (Exception error) {
                    Log.w("DartScoreReview", "Could not prepare in-app review", error);
                    inAppReviewInProgress = false;
                }
            });
        } catch (Exception error) {
            Log.w("DartScoreReview", "In-app review API unavailable", error);
            inAppReviewInProgress = false;
        }
    }

    private void openStoreListingNative() {
        String packageId = getPackageName();
        Intent marketIntent = new Intent(
            Intent.ACTION_VIEW,
            Uri.parse("market://details?id=" + packageId)
        );

        try {
            startActivity(marketIntent);
        } catch (Exception ignored) {
            startActivity(new Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://play.google.com/store/apps/details?id=" + packageId)
            ));
        }
    }

    private void shareAppNative(String title, String text, String url) {
        String safeTitle = (title == null || title.trim().isEmpty()) ? "DartScore Pro" : title.trim();
        String safeText = text == null ? "" : text.trim();
        String safeUrl = (url == null || url.trim().isEmpty())
            ? "https://play.google.com/store/apps/details?id=com.randis2288.dartscorepro"
            : url.trim();

        String message = safeText.isEmpty() ? safeUrl : safeText + "\n" + safeUrl;

        Intent sendIntent = new Intent(Intent.ACTION_SEND);
        sendIntent.setType("text/plain");
        sendIntent.putExtra(Intent.EXTRA_SUBJECT, safeTitle);
        sendIntent.putExtra(Intent.EXTRA_TEXT, message);

        try {
            startActivity(Intent.createChooser(sendIntent, null));
        } catch (Exception e) {
            nativeToast("Sdílení nejde otevřít.");
        }
    }

    private void nativeToast(String message) {
        runOnUiThread(() ->
            Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        );
    }

    @Override
    public void onPurchasesUpdated(BillingResult billingResult, List<Purchase> purchases) {
        if (billingResult.getResponseCode() == BillingClient.BillingResponseCode.OK
            && purchases != null) {
            for (Purchase purchase : purchases) {
                handlePremiumPurchase(purchase, "Premium aktivováno");
            }
            return;
        }

        if (billingResult.getResponseCode() == BillingClient.BillingResponseCode.USER_CANCELED) {
            nativeToast("Nákup byl zrušen.");
            return;
        }

        nativeToast("Nákup selhal: " + billingResult.getDebugMessage());
    }


    private void initTextToSpeech() {
        ttsReady = false;

        textToSpeech = new TextToSpeech(this, status -> {
            runOnUiThread(() -> {
                ttsReady = status == TextToSpeech.SUCCESS;

                if (ttsReady && pendingSpeechText != null) {
                    String text = pendingSpeechText;
                    String lang = pendingSpeechLang;

                    pendingSpeechText = null;
                    pendingSpeechLang = null;

                    speakNative(text, lang);
                }
            });
        });
    }

    private void restartTextToSpeech(String text, String lang) {
        pendingSpeechText = text;
        pendingSpeechLang = lang;
        ttsReady = false;
        activeSpeechLanguageTag = null;

        if (textToSpeech != null) {
            textToSpeech.stop();
            textToSpeech.shutdown();
            textToSpeech = null;
        }

        initTextToSpeech();
    }

    private String languageTagForSpeech(String lang) {
        if (lang == null) return "cs-CZ";

        switch (lang.trim()) {
            case "cs":
                return "cs-CZ";
            case "en":
                return "en-US";
            case "de":
                return "de-DE";
            case "es":
                return "es-ES";
            case "nl":
                return "nl-NL";
            case "ru":
                return "ru-RU";
            case "zh":
                return "zh-CN";
            case "fr":
                return "fr-FR";
            default:
                return "cs-CZ";
        }
    }

    private Locale localeForSpeech(String lang) {
        return Locale.forLanguageTag(languageTagForSpeech(lang));
    }

    private Voice chooseVoiceForLocale(Locale locale) {
        if (textToSpeech == null || locale == null || textToSpeech.getVoices() == null) {
            return null;
        }

        String requestedTag = locale.toLanguageTag();
        String requestedLanguage = locale.getLanguage();
        Voice sameLanguageVoice = null;

        for (Voice voice : textToSpeech.getVoices()) {
            if (voice == null || voice.getLocale() == null) continue;

            Locale voiceLocale = voice.getLocale();
            String voiceTag = voiceLocale.toLanguageTag();

            if (requestedTag.equalsIgnoreCase(voiceTag)) {
                return voice;
            }

            if (sameLanguageVoice == null && requestedLanguage.equalsIgnoreCase(voiceLocale.getLanguage())) {
                sameLanguageVoice = voice;
            }
        }

        return sameLanguageVoice;
    }

    private String languageDisplayName(String languageTag) {
        Locale locale = Locale.forLanguageTag(languageTag);
        String displayName = locale.getDisplayLanguage(locale);

        if (displayName == null || displayName.trim().isEmpty()) {
            return languageTag;
        }

        return displayName;
    }

    private void promptInstallTtsData(String languageTag) {
        boolean french = "fr-FR".equalsIgnoreCase(languageTag);
        nativeToast(french ? "La voix française n’est pas installée. Téléchargez les données vocales."
            : "Hlas pro jazyk " + languageDisplayName(languageTag) + " v telefonu chybí. Stáhni hlasová data.");

        if (languageTag != null
            && languageTag.equalsIgnoreCase(lastTtsInstallPromptLanguageTag)) {
            return;
        }

        lastTtsInstallPromptLanguageTag = languageTag;

        try {
            Intent installIntent = new Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA);
            startActivityForResult(installIntent, TTS_INSTALL_REQUEST_CODE);
        } catch (Exception e) {
            nativeToast(french ? "Impossible d’ouvrir l’installation des voix. Vérifiez les paramètres de synthèse vocale d’Android."
                : "Instalaci hlasů nejde otevřít. Zkontroluj Převod textu na řeč v Androidu.");
        }
    }

    private void speakNative(String text, String lang) {
        if (text == null || text.trim().isEmpty()) return;

        if (!ttsReady || textToSpeech == null) {
            pendingSpeechText = text;
            pendingSpeechLang = lang;
            return;
        }

        String requestedLanguageTag = languageTagForSpeech(lang);

        if (activeSpeechLanguageTag != null
            && !activeSpeechLanguageTag.equalsIgnoreCase(requestedLanguageTag)) {
            restartTextToSpeech(text, lang);
            return;
        }

        Locale locale = Locale.forLanguageTag(requestedLanguageTag);

        textToSpeech.stop();

        int result = textToSpeech.setLanguage(locale);

        if (result == TextToSpeech.LANG_MISSING_DATA
            || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            pendingSpeechText = text;
            pendingSpeechLang = lang;
            activeSpeechLanguageTag = null;
            promptInstallTtsData(requestedLanguageTag);
            return;
        }

        Voice voice = chooseVoiceForLocale(locale);
        if (voice != null) {
            int voiceResult = textToSpeech.setVoice(voice);
            if (voiceResult == TextToSpeech.ERROR) {
                textToSpeech.setLanguage(locale);
            }
        }

        activeSpeechLanguageTag = requestedLanguageTag;

        textToSpeech.speak(
            text,
            TextToSpeech.QUEUE_FLUSH,
            null,
            "dartscore-pro-" + System.currentTimeMillis()
        );
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) {
            webView.goBack();
            return;
        }

        super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        if (appUpdateManager != null && updateInstallListener != null) {
            appUpdateManager.unregisterListener(updateInstallListener);
        }

        if (adView != null) {
            adView.destroy();
        }

        if (billingClient != null && billingClient.isReady()) {
            billingClient.endConnection();
        }

        pendingSpeechText = null;
        pendingSpeechLang = null;
        activeSpeechLanguageTag = null;

        if (textToSpeech != null) {
            textToSpeech.stop();
            textToSpeech.shutdown();
        }

        super.onDestroy();
    }

    private class DartScoreBridge {
        @JavascriptInterface
        public void hapticTap() {
            runOnUiThread(() -> {
                Vibrator vibrator = (Vibrator) getSystemService(VIBRATOR_SERVICE);
                if (vibrator == null || !vibrator.hasVibrator()) return;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK));
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createOneShot(KEY_HAPTIC_DURATION_MS, VibrationEffect.DEFAULT_AMPLITUDE));
                } else {
                    vibrator.vibrate(KEY_HAPTIC_DURATION_MS);
                }
            });
        }


        @JavascriptInterface
        public void setPremium(boolean isPremium) {
            runOnUiThread(() -> setPremiumState(isPremium));
        }

        @JavascriptInterface
        public void buyPremium() {
            runOnUiThread(MainWebViewActivity.this::launchPremiumPurchase);
        }

        @JavascriptInterface
        public void rateApp() {
            // A user-tapped rating button opens Play Store; the quota-controlled
            // review API is intentionally reserved for automatic prompts.
            runOnUiThread(MainWebViewActivity.this::openStoreListingNative);
        }

        @JavascriptInterface
        public void requestInAppReview() {
            runOnUiThread(MainWebViewActivity.this::requestInAppReviewNative);
        }

        @JavascriptInterface
        public void restorePremium() {
            runOnUiThread(() -> restorePremiumInternal(true));
        }

        @JavascriptInterface
        public boolean isPrivacyOptionsRequired() {
            return MainWebViewActivity.this.isPrivacyOptionsRequired();
        }

        @JavascriptInterface
        public void showPrivacyOptions() {
            runOnUiThread(MainWebViewActivity.this::showPrivacyOptionsNative);
        }

        @JavascriptInterface
        public void shareApp(String title, String text, String url) {
            runOnUiThread(() -> shareAppNative(title, text, url));
        }

        @JavascriptInterface
        public void recordNonX01Start(String mode) {
            runOnUiThread(() -> recordNonX01LobbyStartInternal(mode));
        }

        @JavascriptInterface
        public void showNonX01AfterGameBoundary(String mode) {
            runOnUiThread(() -> showNonX01AfterGameBoundaryInternal(mode));
        }

        @JavascriptInterface
        public String getLastInterstitialShownAt() {
            return String.valueOf(InterstitialCadence.lastShownAt(getApplicationContext()));
        }

        @JavascriptInterface
        public void logAnalyticsEvent(String encodedQuery) {
            runOnUiThread(() -> logAnalyticsEventInternal(encodedQuery));
        }

        @JavascriptInterface
        public void requestInterstitialEvent(String encodedQuery) {
            runOnUiThread(() -> requestInterstitialEventInternal(encodedQuery));
        }

        @JavascriptInterface
        public void showInterstitial() {
            runOnUiThread(MainWebViewActivity.this::showInterstitialInternal);
        }

        @JavascriptInterface
        public void speak(String text, String lang) {
            runOnUiThread(() -> speakNative(text, lang));
        }
    }
}

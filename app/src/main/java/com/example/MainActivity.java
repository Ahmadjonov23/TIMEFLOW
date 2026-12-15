package com.example;

import android.annotation.SuppressLint;
import android.content.res.Configuration;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.ViewGroup;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;

import androidx.activity.ComponentActivity;
import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.webkit.WebViewAssetLoader;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Main launcher Activity hosting the offline TimeFlow HTML5 experience inside a hardened,
 * edge-to-edge WebView served from a secure HTTPS origin via WebViewAssetLoader.
 */
public class MainActivity extends ComponentActivity {

    private static final String ASSET_HOST = "appassets.androidplatform.net";
    private static final String ENTRY_URL =
            "https://appassets.androidplatform.net/assets/TIMEFLOW_ae7b136a.html";
    private static final String JS_BRIDGE_NAME = "TimeFlowAndroid";

    private FrameLayout rootContainer;
    private WebView webView;
    private WebViewAssetLoader assetLoader;

    private String pendingBackupJson;
    private int lastTopInsetDp = 0;
    private int lastBottomInsetDp = 0;
    private boolean pageLoaded = false;

    private final ActivityResultLauncher<String> createBackupLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.CreateDocument("application/json"),
                    this::writeBackupToUri
            );

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        EdgeToEdge.enable(this);
        super.onCreate(savedInstanceState);

        rootContainer = new FrameLayout(this);
        rootContainer.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));

        webView = new WebView(this);
        webView.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));
        webView.setBackgroundColor(Color.TRANSPARENT);
        rootContainer.addView(webView);
        setContentView(rootContainer);

        updateSystemBarAppearance();
        setupEdgeToEdgeInsets();
        setupAssetLoader();
        configureWebView();
        setupBackNavigation();

        if (savedInstanceState == null) {
            webView.loadUrl(ENTRY_URL);
        } else {
            webView.restoreState(savedInstanceState);
        }
    }

    private void setupAssetLoader() {
        assetLoader = new WebViewAssetLoader.Builder()
                .setDomain(ASSET_HOST)
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this))
                .build();
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void configureWebView() {
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setSupportMultipleWindows(false);
        settings.setBuiltInZoomControls(false);
        settings.setDisplayZoomControls(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);

        webView.setOverScrollMode(WebView.OVER_SCROLL_NEVER);
        webView.addJavascriptInterface(
                new TimeFlowBridge((jsonContent, suggestedFileName) ->
                        runOnUiThread(() -> launchBackupExport(jsonContent, suggestedFileName))),
                JS_BRIDGE_NAME
        );

        webView.setWebChromeClient(new WebChromeClient());
        webView.setWebViewClient(new WebViewClient() {
            @Nullable
            @Override
            public WebResourceResponse shouldInterceptRequest(
                    WebView view,
                    WebResourceRequest request
            ) {
                Uri url = request.getUrl();
                if (ASSET_HOST.equals(url.getHost())) {
                    return assetLoader.shouldInterceptRequest(url);
                }
                return new WebResourceResponse(
                        "text/plain",
                        "utf-8",
                        403,
                        "Offline Only",
                        null,
                        new ByteArrayInputStream(new byte[0])
                );
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri url = request.getUrl();
                return !ASSET_HOST.equals(url.getHost());
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                pageLoaded = true;
                injectSafeAreaCss();
                injectBackupHook();
            }
        });
    }

    private void setupEdgeToEdgeInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(rootContainer, (view, windowInsets) -> {
            Insets sysBars = windowInsets.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout()
            );
            Insets ime = windowInsets.getInsets(WindowInsetsCompat.Type.ime());

            float density = getResources().getDisplayMetrics().density;
            if (density <= 0f) {
                density = 1f;
            }
            lastTopInsetDp = Math.round(sysBars.top / density);
            lastBottomInsetDp = Math.round(sysBars.bottom / density);

            // Resize container above the soft keyboard when IME is visible while keeping
            // edge-to-edge background under system bars at rest.
            view.setPadding(sysBars.left, 0, sysBars.right, Math.max(0, ime.bottom));

            if (pageLoaded) {
                injectSafeAreaCss();
            }
            return WindowInsetsCompat.CONSUMED;
        });
    }

    private void injectSafeAreaCss() {
        if (webView == null) {
            return;
        }
        String js = "(function(){"
                + "var id='tf-android-insets';"
                + "var el=document.getElementById(id);"
                + "if(!el){el=document.createElement('style');el.id=id;document.head.appendChild(el);}"
                + "el.textContent="
                + "':root{padding-top:" + lastTopInsetDp + "px!important;padding-bottom:" + lastBottomInsetDp + "px!important;}'"
                + "+'html{scroll-padding-top:" + lastTopInsetDp + "px!important;}'"
                + "+'.bnav{bottom:" + (10 + lastBottomInsetDp) + "px!important;}'"
                + "+'.fmini{bottom:" + (86 + lastBottomInsetDp) + "px!important;}'"
                + "+'.mpanel{bottom:" + (88 + lastBottomInsetDp) + "px!important;}';"
                + "})();";
        webView.evaluateJavascript(js, null);
    }

    private void injectBackupHook() {
        if (webView == null) {
            return;
        }
        String js = "(function(){"
                + "if(window.__tfAndroidHook)return;"
                + "window.__tfAndroidHook=true;"
                + "var origCreate=URL.createObjectURL.bind(URL);"
                + "var blobMap=new WeakMap(),urlMap=new Map();"
                + "var OrigBlob=window.Blob;"
                + "window.Blob=function(parts,opts){"
                + "  var b=new OrigBlob(parts,opts);"
                + "  try{if(parts&&parts.length)blobMap.set(b,parts.join(''));}catch(e){}"
                + "  return b;"
                + "};"
                + "window.Blob.prototype=OrigBlob.prototype;"
                + "URL.createObjectURL=function(obj){"
                + "  var u=origCreate(obj);"
                + "  try{if(blobMap.has(obj))urlMap.set(u,blobMap.get(obj));}catch(e){}"
                + "  return u;"
                + "};"
                + "var origClick=HTMLAnchorElement.prototype.click;"
                + "HTMLAnchorElement.prototype.click=function(){"
                + "  try{"
                + "    if(this.download&&this.href&&urlMap.has(this.href)&&window." + JS_BRIDGE_NAME + "){"
                + "      window." + JS_BRIDGE_NAME + ".exportBackup(urlMap.get(this.href),this.download||'timeflow-backup.json');"
                + "      return;"
                + "    }"
                + "  }catch(e){}"
                + "  return origClick.apply(this,arguments);"
                + "};"
                + "})();";
        webView.evaluateJavascript(js, null);
    }

    private void setupBackNavigation() {
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (webView == null) {
                    finish();
                    return;
                }
                String backJs = "(function(){"
                        + "var rv=document.querySelector('.rev');"
                        + "if(rv){var cb=rv.querySelector('[data-act=\"aclose\"],[data-act=\"rclose\"]');if(cb)cb.click();else rv.remove();return 'handled';}"
                        + "var ms=document.querySelector('.msheet.open');"
                        + "if(ms){var mb=document.querySelector('[data-act=\"more\"]');if(mb)mb.click();return 'handled';}"
                        + "var active=document.querySelector('.bnav .bn.on');"
                        + "if(active&&active.dataset&&active.dataset.v!=='home'){var hb=document.querySelector('.bnav .bn[data-v=\"home\"]');if(hb){hb.click();return 'handled';}}"
                        + "return 'exit';"
                        + "})();";
                webView.evaluateJavascript(backJs, value -> {
                    if ((value == null || !value.contains("handled")) && !isFinishing()) {
                        finish();
                    }
                });
            }
        });
    }

    private void launchBackupExport(@NonNull String jsonContent, @NonNull String fileName) {
        pendingBackupJson = jsonContent;
        createBackupLauncher.launch(fileName);
    }

    private void writeBackupToUri(@Nullable Uri uri) {
        String content = pendingBackupJson;
        pendingBackupJson = null;
        if (uri == null || content == null) {
            return;
        }
        try (OutputStream out = getContentResolver().openOutputStream(uri)) {
            if (out != null) {
                out.write(content.getBytes(StandardCharsets.UTF_8));
                out.flush();
                Toast.makeText(this, R.string.backup_saved, Toast.LENGTH_SHORT).show();
                return;
            }
        } catch (IOException ignored) {
        }
        Toast.makeText(this, R.string.backup_save_failed, Toast.LENGTH_SHORT).show();
    }

    private void updateSystemBarAppearance() {
        int nightModeFlags = getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK;
        boolean isNight = nightModeFlags == Configuration.UI_MODE_NIGHT_YES;
        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        controller.setAppearanceLightStatusBars(!isNight);
        controller.setAppearanceLightNavigationBars(!isNight);
        rootContainer.setBackgroundColor(
                getColor(isNight ? R.color.surface_dark : R.color.surface_light)
        );
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        updateSystemBarAppearance();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (webView != null) {
            webView.saveState(outState);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (webView != null) {
            webView.onResume();
        }
        updateSystemBarAppearance();
    }

    @Override
    protected void onPause() {
        if (webView != null) {
            webView.onPause();
        }
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (webView != null) {
            webView.removeJavascriptInterface(JS_BRIDGE_NAME);
            rootContainer.removeView(webView);
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }
}

package com.pureshield.blocker.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.pureshield.blocker.data.BlockReason
import java.io.ByteArrayInputStream
import java.net.URLEncoder

private const val YOUTUBE_HOME_URL = "https://m.youtube.com"
private const val GOOGLE_SAFE_URL = "https://www.google.com/?safe=active"

private val YOUTUBE_AD_BLOCK_JS = """
    (function() {
      if (window.__besafeAdGuardInstalled) return;
      window.__besafeAdGuardInstalled = true;

      const styleId = 'besafe-adblock-css';
      if (!document.getElementById(styleId)) {
        const style = document.createElement('style');
        style.id = styleId;
        style.textContent = `
          ytm-promoted-sparkles-web-renderer,
          ytm-ad-slot-renderer,
          ytd-ad-slot-renderer,
          ytm-companion-ad-renderer,
          ytd-companion-slot-renderer,
          ytm-statement-banner-renderer,
          ytd-statement-banner-renderer,
          ytd-banner-promo-renderer,
          ytd-video-masthead-ad-v3-renderer,
          #player-ads,
          #masthead-ad,
          .ytp-ad-module,
          .ytp-ad-overlay-container,
          .ytp-ad-image-overlay,
          .video-ads {
            display: none !important;
            height: 0 !important;
            opacity: 0 !important;
            pointer-events: none !important;
          }
        `;
        (document.head || document.documentElement).appendChild(style);
      }

      function stripAndSkipAds() {
        try {
          if (window.ytInitialPlayerResponse && window.ytInitialPlayerResponse.adPlacements) {
            window.ytInitialPlayerResponse.adPlacements = [];
          }
          const skipSelectors = [
            '.ytp-ad-skip-button',
            '.ytp-ad-skip-button-modern',
            '.ytp-skip-ad-button',
            'button[class*="skip"]'
          ];
          for (const sel of skipSelectors) {
            const btn = document.querySelector(sel);
            if (btn && btn.offsetParent !== null) {
              btn.click();
            }
          }
          const player = document.querySelector('.html5-video-player');
          if (player && (player.classList.contains('ad-showing') || player.classList.contains('ad-interrupting'))) {
            const video = player.querySelector('video');
            if (video) {
              video.muted = true;
              if (isFinite(video.duration) && video.duration > 0) {
                video.currentTime = video.duration;
              }
              video.playbackRate = 16.0;
            }
          }
        } catch (e) {}
      }

      stripAndSkipAds();
      setInterval(stripAndSkipAds, 350);
    })();
""".trimIndent()

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun SafeWatchScreen(
    externalUrl: String?,
    onConsumeExternalUrl: () -> Unit,
    onEvaluateWebUrl: (String, Boolean) -> BlockReason,
    onEvaluateInput: (String, Boolean) -> BlockReason,
    onRecordBlock: (String, BlockReason) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    var addressInput by remember { mutableStateOf(YOUTUBE_HOME_URL) }
    var currentUrl by remember { mutableStateOf(YOUTUBE_HOME_URL) }
    var progress by remember { mutableIntStateOf(0) }
    var canGoBack by remember { mutableStateOf(false) }
    var blockedBanner by remember { mutableStateOf<String?>(null) }
    var customFullscreenView by remember { mutableStateOf<View?>(null) }
    var customFullscreenCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    fun navigateToInput(rawInput: String) {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return

        val looksLikeUrl = !trimmed.contains(' ') && trimmed.contains('.')
        val decision = onEvaluateInput(trimmed, looksLikeUrl)
        if (decision != BlockReason.NONE) {
            onRecordBlock(trimmed, decision)
            blockedBanner = if (decision == BlockReason.ADULT) {
                "Sexual/adult content is blocked on BeSafe."
            } else {
                "Blocked domain: $trimmed"
            }
            return
        }

        val targetUrl = when {
            trimmed.startsWith("http://") || trimmed.startsWith("https://") -> trimmed
            looksLikeUrl -> "https://$trimmed"
            else -> "https://www.google.com/search?safe=active&q=${URLEncoder.encode(trimmed, "UTF-8")}"
        }
        blockedBanner = null
        currentUrl = targetUrl
        addressInput = targetUrl
        webViewRef?.loadUrl(targetUrl)
    }

    LaunchedEffect(externalUrl, webViewRef) {
        if (!externalUrl.isNullOrBlank() && webViewRef != null) {
            navigateToInput(externalUrl)
            onConsumeExternalUrl()
        }
    }

    BackHandler(enabled = customFullscreenView != null || canGoBack) {
        if (customFullscreenView != null) {
            customFullscreenCallback?.onCustomViewHidden()
            customFullscreenView = null
            customFullscreenCallback = null
        } else {
            webViewRef?.goBack()
        }
    }

    if (customFullscreenView != null) {
        AndroidView(
            factory = { ctx ->
                FrameLayout(ctx).apply {
                    setBackgroundColor(android.graphics.Color.BLACK)
                    addView(
                        customFullscreenView,
                        ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    )
                }
            },
            modifier = Modifier.fillMaxSize()
        )
        return
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Compact Search / URL Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surface)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = { webViewRef?.goBack() },
                enabled = canGoBack,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = if (canGoBack) colors.onSurface else colors.onSurfaceVariant.copy(alpha = 0.4f)
                )
            }

            OutlinedTextField(
                value = addressInput,
                onValueChange = { addressInput = it },
                singleLine = true,
                placeholder = { Text("Search or URL", fontSize = 12.sp) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { navigateToInput(addressInput) }),
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 4.dp)
            )

            IconButton(
                onClick = { navigateToInput(addressInput) },
                modifier = Modifier.size(36.dp)
            ) {
                Icon(Icons.Rounded.Search, contentDescription = "Go", tint = colors.primary)
            }

            IconButton(
                onClick = { webViewRef?.reload() },
                modifier = Modifier.size(36.dp)
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Reload", tint = colors.onSurface)
            }
        }

        // Quick shortcut bar + Ad-Free YouTube indicator
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surface)
                .padding(horizontal = 10.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AssistChip(
                onClick = { navigateToInput(YOUTUBE_HOME_URL) },
                leadingIcon = {
                    Icon(
                        Icons.Rounded.PlayCircle,
                        contentDescription = null,
                        tint = colors.error,
                        modifier = Modifier.size(16.dp)
                    )
                },
                label = { Text("YouTube Ad-Free", fontSize = 11.sp) }
            )
            AssistChip(
                onClick = { navigateToInput(GOOGLE_SAFE_URL) },
                leadingIcon = {
                    Icon(
                        Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(16.dp)
                    )
                },
                label = { Text("SafeSearch", fontSize = 11.sp) }
            )
        }

        if (progress in 1..99) {
            LinearProgressIndicator(
                progress = { progress / 100f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
                color = colors.primary
            )
        }

        blockedBanner?.let { msg ->
            Surface(
                color = colors.error.copy(alpha = 0.16f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                shape = RoundedCornerShape(10.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = colors.error,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = msg,
                        color = colors.onSurface,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { blockedBanner = null },
                        modifier = Modifier.size(24.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Dismiss",
                            tint = colors.onSurface,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        Box(modifier = Modifier.weight(1f)) {
            AndroidView(
                factory = { context ->
                    WebView(context).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            mediaPlaybackRequiresUserGesture = false
                            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                            loadWithOverviewMode = true
                            useWideViewPort = true
                            setSupportZoom(true)
                            builtInZoomControls = true
                            displayZoomControls = false
                        }

                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                progress = newProgress
                            }

                            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                                customFullscreenView = view
                                customFullscreenCallback = callback
                            }

                            override fun onHideCustomView() {
                                customFullscreenView = null
                                customFullscreenCallback?.onCustomViewHidden()
                                customFullscreenCallback = null
                            }
                        }

                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean {
                                val url = request?.url?.toString() ?: return false
                                // Prevent YouTube web from jumping back into the ad-filled YouTube app
                                if (!url.startsWith("http://") && !url.startsWith("https://")) {
                                    return true
                                }
                                val decision = onEvaluateWebUrl(url, true)
                                if (decision == BlockReason.ADULT || decision == BlockReason.CUSTOM) {
                                    onRecordBlock(url.substringAfter("://").substringBefore('/'), decision)
                                    blockedBanner = "Blocked by BeSafe (${decision.label})"
                                    return true
                                }
                                return false
                            }

                            override fun shouldInterceptRequest(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): WebResourceResponse? {
                                val url = request?.url?.toString() ?: return null
                                if (!url.startsWith("http://") && !url.startsWith("https://")) return null

                                val decision = onEvaluateWebUrl(url, request?.isForMainFrame == true)
                                if (decision != BlockReason.NONE) {
                                    val host = url.substringAfter("://").substringBefore('/')
                                    onRecordBlock(host, decision)
                                    return WebResourceResponse(
                                        "text/plain",
                                        "utf-8",
                                        ByteArrayInputStream(ByteArray(0))
                                    )
                                }
                                return null
                            }

                            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                super.onPageStarted(view, url, favicon)
                                if (!url.isNullOrBlank()) {
                                    currentUrl = url
                                    addressInput = url
                                }
                                canGoBack = view?.canGoBack() == true
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                canGoBack = view?.canGoBack() == true
                                if (url != null && url.contains("youtube.com")) {
                                    view?.evaluateJavascript(YOUTUBE_AD_BLOCK_JS, null)
                                }
                            }

                            override fun doUpdateVisitedHistory(
                                view: WebView?,
                                url: String?,
                                isReload: Boolean
                            ) {
                                super.doUpdateVisitedHistory(view, url, isReload)
                                if (!url.isNullOrBlank()) {
                                    currentUrl = url
                                    addressInput = url
                                    if (url.contains("youtube.com")) {
                                        view?.evaluateJavascript(YOUTUBE_AD_BLOCK_JS, null)
                                    }
                                }
                                canGoBack = view?.canGoBack() == true
                            }
                        }

                        loadUrl(currentUrl)
                        webViewRef = this
                    }
                },
                update = { view ->
                    canGoBack = view.canGoBack()
                },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

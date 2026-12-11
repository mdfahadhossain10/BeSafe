package com.pureshield.blocker.guard

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.pureshield.blocker.PureShieldApp
import com.pureshield.blocker.data.BlockReason
import com.pureshield.blocker.ui.BlockedOverlayActivity
import java.util.Locale

class ContentGuardAccessibilityService : AccessibilityService() {

    private var lastTriggerTimeMs = 0L

    private val monitoredPackages = setOf(
        "com.android.chrome",
        "com.chrome.beta",
        "com.chrome.dev",
        "com.sec.android.app.sbrowser",
        "org.mozilla.firefox",
        "org.mozilla.fenix",
        "com.microsoft.emmx",
        "com.opera.browser",
        "com.opera.mini.native",
        "com.opera.gx",
        "com.brave.browser",
        "com.duckduckgo.mobile.android",
        "com.kiwibrowser.browser",
        "com.vivaldi.browser",
        "com.UCMobile.intl",
        "com.mi.globalbrowser",
        "com.heytap.browser",
        "com.vivo.browser",
        "com.huawei.browser",
        "com.android.browser",
        "com.google.android.googlequicksearchbox",
        "com.google.android.youtube",
        "com.reddit.frontpage",
        "com.twitter.android",
        "com.facebook.katana",
        "com.instagram.android",
        "org.telegram.messenger",
        "com.zhiliaoapp.musically",
        "com.ss.android.ugc.trill"
    )

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName) return

        val app = application as? PureShieldApp ?: return
        val repo = app.repository
        val prefs = repo.prefs

        if (!prefs.accessibilityGuardEnabled) return
        if (!prefs.adultBlockingEnabled && !prefs.adBlockingEnabled) return

        val now = System.currentTimeMillis()
        if (now - lastTriggerTimeMs < 1400L) return

        val root = rootInActiveWindow ?: return
        try {
            // Anti-tamper check in System Settings when PIN lock is active (works with VPN ON or OFF)
            if (pkg == "com.android.settings" && prefs.hasPin() && (prefs.vpnShouldRun || prefs.adultBlockingEnabled)) {
                if (detectsTamperScreen(root)) {
                    lastTriggerTimeMs = now
                    performGlobalAction(GLOBAL_ACTION_BACK)
                    launchBlockedScreen(isTamper = true, detail = "Protection is PIN-locked")
                    return
                }
            }

            if (pkg !in monitoredPackages) return

            val match = findBlockedContentInNode(
                node = root,
                depth = 0,
                adEnabled = prefs.adBlockingEnabled,
                adultEnabled = prefs.adultBlockingEnabled
            )
            if (match != null) {
                val (matchedText, reason) = match
                lastTriggerTimeMs = now
                repo.recordAccessibilityBlock(matchedText, reason)
                performGlobalAction(GLOBAL_ACTION_BACK)
                if (reason != BlockReason.AD) {
                    performGlobalAction(GLOBAL_ACTION_HOME)
                    launchBlockedScreen(isTamper = false, detail = matchedText)
                }
            }
        } finally {
            @Suppress("DEPRECATION")
            root.recycle()
        }
    }

    override fun onInterrupt() = Unit

    private fun findBlockedContentInNode(
        node: AccessibilityNodeInfo?,
        depth: Int,
        adEnabled: Boolean,
        adultEnabled: Boolean
    ): Pair<String, BlockReason>? {
        if (node == null || depth > 14) return null

        val repo = (application as? PureShieldApp)?.repository ?: return null
        val viewId = node.viewIdResourceName?.lowercase(Locale.US) ?: ""
        val isUrlField = viewId.contains("url") ||
            viewId.contains("address") ||
            viewId.contains("omnibox")
        val isSearchOrTitle = node.isEditable ||
            viewId.contains("search") ||
            viewId.contains("title")

        val text = node.text?.toString()
        if (!text.isNullOrBlank() && (isUrlField || isSearchOrTitle || depth <= 4)) {
            val reason = repo.blocklistEngine.evaluateBrowserText(
                rawText = text,
                isUrlField = isUrlField,
                adEnabled = adEnabled,
                adultEnabled = adultEnabled
            )
            if (reason != BlockReason.NONE) {
                return text.take(60) to reason
            }
        }

        val desc = node.contentDescription?.toString()
        if (!desc.isNullOrBlank() && depth <= 4 && adultEnabled) {
            if (repo.blocklistEngine.containsAdultContentText(desc)) {
                return desc.take(60) to BlockReason.ADULT
            }
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val match = try {
                findBlockedContentInNode(child, depth + 1, adEnabled, adultEnabled)
            } finally {
                @Suppress("DEPRECATION")
                child.recycle()
            }
            if (match != null) return match
        }
        return null
    }

    private fun detectsTamperScreen(root: AccessibilityNodeInfo): Boolean {
        val texts = ArrayList<String>(40)
        collectTexts(root, texts, 0)
        val joined = texts.joinToString(" ").lowercase(Locale.US)
        if (!joined.contains("besafe") && !joined.contains("pureshield")) return false

        return joined.contains("disconnect") ||
            joined.contains("forget vpn") ||
            joined.contains("uninstall") ||
            joined.contains("force stop") ||
            joined.contains("deactivate")
    }

    private fun collectTexts(node: AccessibilityNodeInfo?, out: MutableList<String>, depth: Int) {
        if (node == null || depth > 12 || out.size >= 40) return
        node.text?.toString()?.let { if (it.isNotBlank()) out.add(it) }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            try {
                collectTexts(child, out, depth + 1)
            } finally {
                @Suppress("DEPRECATION")
                child.recycle()
            }
        }
    }

    private fun launchBlockedScreen(isTamper: Boolean, detail: String) {
        val intent = Intent(this, BlockedOverlayActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(BlockedOverlayActivity.EXTRA_IS_TAMPER, isTamper)
            putExtra(BlockedOverlayActivity.EXTRA_DETAIL, detail)
        }
        startActivity(intent)
    }
}

package com.pureshield.blocker.data

import android.content.Context
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

enum class BlockReason(val label: String) {
    NONE("Allowed"),
    AD("Ad / Tracker"),
    ADULT("Sexual / Adult"),
    BYPASS("DoH Bypass"),
    CUSTOM("Custom Rule"),
    UPSTREAM_FAMILY("Family DNS")
}

data class BlocklistStats(
    val adDomainsCount: Int = 0,
    val adultDomainsCount: Int = 0,
    val adultKeywordsCount: Int = 0,
    val bypassDomainsCount: Int = 0
)

class BlocklistEngine(private val context: Context) {

    @Volatile
    private var adDomains: Set<String> = emptySet()

    @Volatile
    private var adultDomains: Set<String> = emptySet()

    @Volatile
    private var dohBypassDomains: Set<String> = emptySet()

    @Volatile
    private var adultKeywords: List<String> = emptyList()

    @Volatile
    private var customBlocked: Set<String> = emptySet()

    @Volatile
    private var customAllowed: Set<String> = emptySet()

    private val adultTlds = setOf("xxx", "porn", "sex", "adult", "sexy", "cam", "webcam")

    private val safeDomainsWhitelist = setOf(
        "google.com", "www.google.com", "youtube.com", "www.youtube.com",
        "m.youtube.com", "youtu.be", "wikipedia.org", "en.wikipedia.org",
        "github.com", "android.com", "whatsapp.com", "play.google.com",
        "cloudflare.com", "microsoft.com", "apple.com",
        "family.adguard-dns.com", "dns-family.adguard.com",
        "family.cloudflare-dns.com", "adult-filter-dns.cleanbrowsing.org",
        "family-filter-dns.cleanbrowsing.org", "doh.cleanbrowsing.org"
    )

    fun reload(prefs: ShieldPreferences): BlocklistStats {
        val ads = HashSet<String>(4096)
        val adult = HashSet<String>(4096)
        val bypass = HashSet<String>(128)
        val keywords = ArrayList<String>(128)

        loadDomainAsset("ad_domains.txt", ads)
        loadDomainAsset("adult_domains.txt", adult)
        loadDomainAsset("doh_bypass_domains.txt", bypass)
        loadKeywordAsset("adult_keywords.txt", keywords)

        // Load optional synced hosts files if downloaded
        val listDir = File(context.filesDir, "lists")
        loadHostsFile(File(listDir, "downloaded_ads.txt"), ads)
        loadHostsFile(File(listDir, "downloaded_adult.txt"), adult)

        adDomains = ads
        adultDomains = adult
        dohBypassDomains = bypass
        adultKeywords = keywords.distinct()
        customBlocked = prefs.customBlockedDomains.map { normalizeDomain(it) }.filter { it.isNotEmpty() }.toSet()
        customAllowed = prefs.customAllowedDomains.map { normalizeDomain(it) }.filter { it.isNotEmpty() }.toSet()

        return BlocklistStats(
            adDomainsCount = ads.size,
            adultDomainsCount = adult.size,
            adultKeywordsCount = adultKeywords.size,
            bypassDomainsCount = bypass.size
        )
    }

    fun updateCustomLists(prefs: ShieldPreferences) {
        customBlocked = prefs.customBlockedDomains.map { normalizeDomain(it) }.filter { it.isNotEmpty() }.toSet()
        customAllowed = prefs.customAllowedDomains.map { normalizeDomain(it) }.filter { it.isNotEmpty() }.toSet()
    }

    fun evaluateDomain(
        rawDomain: String,
        adEnabled: Boolean,
        adultEnabled: Boolean,
        strictBypassEnabled: Boolean
    ): BlockReason {
        val domain = normalizeDomain(rawDomain)
        if (domain.isEmpty() || !domain.contains('.')) return BlockReason.NONE

        // Explicit custom blocks always apply first
        if (matchesDomainSet(domain, customBlocked)) {
            return BlockReason.CUSTOM
        }

        // Never block Family-Safe DNS endpoints required by Android Private DNS
        if (matchesDomainSet(domain, safeDomainsWhitelist)) {
            return BlockReason.NONE
        }

        // Strict adult content checks (cannot be bypassed by accidental whitelist if core adult list matches,
        // unless explicitly whitelisted by the user with PIN)
        if (matchesDomainSet(domain, customAllowed)) {
            return BlockReason.NONE
        }

        if (adultEnabled) {
            if (matchesDomainSet(domain, adultDomains)) {
                return BlockReason.ADULT
            }
            val tld = domain.substringAfterLast('.', "")
            if (tld in adultTlds) {
                return BlockReason.ADULT
            }
            if (!matchesDomainSet(domain, safeDomainsWhitelist) && matchesAdultKeywordInDomain(domain)) {
                return BlockReason.ADULT
            }
        }

        if (adEnabled && (matchesDomainSet(domain, adDomains) || matchesAdPrefix(domain))) {
            return BlockReason.AD
        }

        if (strictBypassEnabled && matchesDomainSet(domain, dohBypassDomains)) {
            return BlockReason.BYPASS
        }

        return BlockReason.NONE
    }

    private fun matchesAdPrefix(domain: String): Boolean {
        return domain.startsWith("adservice.google.") ||
            domain.startsWith("ads.") ||
            domain.startsWith("adserver.") ||
            domain.startsWith("adservice.") ||
            domain.startsWith("adtrack.") ||
            domain.startsWith("adclick.") ||
            domain.startsWith("popads.")
    }

    fun evaluateBrowserText(
        rawText: String,
        isUrlField: Boolean,
        adEnabled: Boolean,
        adultEnabled: Boolean
    ): BlockReason {
        val text = rawText.trim().lowercase(Locale.US)
        if (text.length < 3) return BlockReason.NONE

        // Check URL / domain tokens in address bar even when VPN is OFF
        if (isUrlField || (!text.contains(' ') && text.contains('.'))) {
            val cleanedUrl = text
                .removePrefix("https://")
                .removePrefix("http://")
                .substringBefore('/')
                .substringBefore('?')
                .substringBefore('#')
                .substringBefore(':')
            if (cleanedUrl.contains('.')) {
                val normalized = normalizeDomain(cleanedUrl)
                if (matchesDomainSet(normalized, customBlocked)) return BlockReason.CUSTOM
                if (!matchesDomainSet(normalized, customAllowed)) {
                    if (adultEnabled) {
                        if (matchesDomainSet(normalized, adultDomains)) return BlockReason.ADULT
                        val tld = normalized.substringAfterLast('.', "")
                        if (tld in adultTlds) return BlockReason.ADULT
                        if (!matchesDomainSet(normalized, safeDomainsWhitelist) &&
                            matchesAdultKeywordInDomain(normalized)
                        ) {
                            return BlockReason.ADULT
                        }
                    }
                    if (adEnabled && matchesDomainSet(normalized, adDomains)) {
                        return BlockReason.AD
                    }
                }
            }
        }

        if (adultEnabled && containsAdultContentText(text)) {
            return BlockReason.ADULT
        }
        return BlockReason.NONE
    }

    fun evaluateWebRequestUrl(
        rawUrl: String,
        isMainFrame: Boolean,
        adEnabled: Boolean,
        adultEnabled: Boolean,
        strictBypassEnabled: Boolean
    ): BlockReason {
        val url = rawUrl.trim().lowercase(Locale.US)
        if (url.isEmpty()) return BlockReason.NONE

        val host = url
            .removePrefix("https://")
            .removePrefix("http://")
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
            .substringBefore(':')

        val domainDecision = evaluateDomain(
            rawDomain = host,
            adEnabled = adEnabled,
            adultEnabled = adultEnabled,
            strictBypassEnabled = strictBypassEnabled
        )
        if (domainDecision != BlockReason.NONE) return domainDecision

        if (adultEnabled && isMainFrame) {
            val pathAndQuery = url.substringAfter(host, "")
            if (pathAndQuery.isNotEmpty() && containsAdultContentText(pathAndQuery.replace('/', ' ').replace('&', ' '))) {
                return BlockReason.ADULT
            }
        }

        if (adEnabled) {
            // YouTube & web video/banner ad URL endpoints (never blocks actual video playback)
            val isYouTubeAdUrl =
                url.contains("/api/stats/ads") ||
                    url.contains("/pagead/") ||
                    url.contains("/ptracking") ||
                    url.contains("/get_midroll_info") ||
                    url.contains("/youtubei/v1/player/ad_break") ||
                    url.contains("/pcs/activeview") ||
                    url.contains("ad_type=") ||
                    url.contains("adformat=") ||
                    url.contains("&oad=") ||
                    (host.contains("googlevideo.com") && (url.contains("&ctier=l") || url.contains("oad=")))

            if (isYouTubeAdUrl) {
                return BlockReason.AD
            }
        }

        return BlockReason.NONE
    }

    fun containsAdultContentText(rawText: String): Boolean {
        val text = rawText.trim().lowercase(Locale.US)
        if (text.length < 3) return false

        // Extract possible domain from URL-like text in browser address bar
        val cleanedUrl = text
            .removePrefix("https://")
            .removePrefix("http://")
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
            .substringBefore(':')

        if (cleanedUrl.contains('.') && !cleanedUrl.contains(' ')) {
            val normalized = normalizeDomain(cleanedUrl)
            if (matchesDomainSet(normalized, adultDomains)) return true
            val tld = normalized.substringAfterLast('.', "")
            if (tld in adultTlds) return true
            if (!matchesDomainSet(normalized, safeDomainsWhitelist) && matchesAdultKeywordInDomain(normalized)) {
                return true
            }
        }

        // Tokenize search query or page title to avoid partial-word false positives
        val tokens = text.split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return false

        for (keyword in adultKeywords) {
            if (tokens.any { it == keyword }) {
                return true
            }
            // Also check concatenated domain-like tokens for longer explicit terms
            if (keyword.length >= 5 && tokens.any { it.contains(keyword) }) {
                return true
            }
        }
        return false
    }

    private fun matchesAdultKeywordInDomain(domain: String): Boolean {
        val labels = domain.split('.')
        for (keyword in adultKeywords) {
            for (label in labels) {
                if (label == keyword || (keyword.length >= 4 && label.contains(keyword))) {
                    return true
                }
            }
        }
        return false
    }

    private fun matchesDomainSet(domain: String, set: Set<String>): Boolean {
        if (set.isEmpty()) return false
        var current = domain
        while (true) {
            if (set.contains(current)) return true
            val dotIndex = current.indexOf('.')
            if (dotIndex < 0 || dotIndex >= current.length - 1) break
            current = current.substring(dotIndex + 1)
        }
        return false
    }

    private fun loadDomainAsset(assetName: String, target: MutableSet<String>) {
        runCatching {
            context.assets.open(assetName).use { stream ->
                BufferedReader(InputStreamReader(stream)).useLines { lines ->
                    lines.forEach { line ->
                        parseHostLine(line)?.let { target.add(it) }
                    }
                }
            }
        }
    }

    private fun loadKeywordAsset(assetName: String, target: MutableList<String>) {
        runCatching {
            context.assets.open(assetName).use { stream ->
                BufferedReader(InputStreamReader(stream)).useLines { lines ->
                    lines.forEach { raw ->
                        val cleaned = raw.substringBefore('#').trim().lowercase(Locale.US)
                        if (cleaned.isNotEmpty()) {
                            target.add(cleaned)
                        }
                    }
                }
            }
        }
    }

    private fun loadHostsFile(file: File, target: MutableSet<String>) {
        if (!file.exists()) return
        runCatching {
            file.bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    parseHostLine(line)?.let { target.add(it) }
                }
            }
        }
    }

    fun syncOnlineBlocklists(): Result<Pair<Int, Int>> {
        return runCatching {
            val listDir = File(context.filesDir, "lists").apply { mkdirs() }

            val adsTarget = File(listDir, "downloaded_ads.txt")
            val adultTarget = File(listDir, "downloaded_adult.txt")

            val adsCount = downloadAndFilterHosts(
                urlStr = "https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts",
                outputFile = adsTarget,
                maxDomains = 120_000
            )
            val adultCount = downloadAndFilterHosts(
                urlStr = "https://raw.githubusercontent.com/StevenBlack/hosts/master/extensions/porn/hosts",
                outputFile = adultTarget,
                maxDomains = 120_000
            )

            Pair(adsCount, adultCount)
        }
    }

    private fun downloadAndFilterHosts(urlStr: String, outputFile: File, maxDomains: Int): Int {
        val tempFile = File(outputFile.parentFile, "${outputFile.name}.tmp")
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 25_000
            requestMethod = "GET"
            setRequestProperty("User-Agent", "BeSafe-Android/1.2")
        }
        var count = 0
        try {
            if (conn.responseCode !in 200..299) {
                throw IllegalStateException("HTTP ${conn.responseCode} fetching blocklist")
            }
            conn.inputStream.bufferedReader().use { reader ->
                tempFile.bufferedWriter().use { writer ->
                    while (count < maxDomains) {
                        val line = reader.readLine() ?: break
                        val domain = parseHostLine(line) ?: continue
                        if (domain == "localhost" || domain == "localhost.localdomain" || domain == "broadcasthost") {
                            continue
                        }
                        writer.write(domain)
                        writer.newLine()
                        count++
                    }
                }
            }
            if (count > 0) {
                if (outputFile.exists()) outputFile.delete()
                tempFile.renameTo(outputFile)
            }
        } finally {
            conn.disconnect()
            if (tempFile.exists()) tempFile.delete()
        }
        return count
    }

    companion object {
        fun normalizeDomain(input: String): String {
            return input.trim()
                .lowercase(Locale.US)
                .removePrefix("http://")
                .removePrefix("https://")
                .substringBefore('/')
                .substringBefore(':')
                .trim('.')
        }

        fun parseHostLine(rawLine: String): String? {
            val noComment = rawLine.substringBefore('#').trim()
            if (noComment.isEmpty()) return null

            // Handle AdBlock syntax like ||example.com^
            if (noComment.startsWith("||") && noComment.endsWith("^")) {
                val inner = noComment.removePrefix("||").removeSuffix("^")
                val norm = normalizeDomain(inner)
                return norm.takeIf { it.contains('.') && !it.contains('*') }
            }
            if (noComment.startsWith("!") || noComment.startsWith("[")) return null

            val parts = noComment.split(Regex("\\s+"))
            val candidate = when {
                parts.size >= 2 && (parts[0] == "0.0.0.0" || parts[0] == "127.0.0.1" || parts[0] == "::") -> parts[1]
                parts.size == 1 -> parts[0]
                else -> return null
            }
            val norm = normalizeDomain(candidate)
            if (norm.isEmpty() || !norm.contains('.') || norm.startsWith("0.0.0.0") || norm == "127.0.0.1") {
                return null
            }
            return norm
        }
    }
}

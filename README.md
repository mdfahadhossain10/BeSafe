# PureShield — Android Ad & Sexual Content Blocker

PureShield is a native Kotlin Android application (Android 8.0+ / API 26–35) that blocks system-wide ads and sexual/adult content without requiring root access.

## Features
1. **System-Wide Local VPN DNS Filter (`ShieldVpnService`)**
   - Routes only DNS traffic through a local TUN interface (`10.111.222.1/32` & `fd00:111:222::1/128`), keeping normal HTTPS/video data at full native speed.
   - Blocks mobile & web ad SDKs (AdMob, DoubleClick, AppLovin, Unity Ads, IronSource, Vungle, Taboola, Outbrain, etc.) and trackers.
   - Blocks adult/pornographic domains, `.xxx`/`.porn`/`.adult` TLDs, explicit domain keywords, and adult ad networks.
   - Prevents DNS-over-HTTPS (DoH) and DNS-over-TLS (port 853) bypasses.
   - Forwards allowed DNS queries to Family-Safe upstream resolvers (AdGuard Family `94.140.14.15`, Cloudflare Family `1.1.1.3`, or CleanBrowsing Adult Filter `185.228.168.10`) to enforce SafeSearch across Google, Bing, and YouTube.
2. **Browser Search & Anti-Tamper Guard (`ContentGuardAccessibilityService`)**
   - Optional Accessibility Service that blocks explicit sexual search terms/URLs in mobile browsers and guards PIN-locked VPN/App settings.
3. **PIN Lock & Uninstall Protection (`ShieldDeviceAdminReceiver`)**
   - Protects stopping the VPN, turning off adult filters, whitelisting domains, and uninstalling the app.
4. **Online Blocklist Sync**
   - Built-in offline blocklists plus one-tap sync for extended community Ad & Adult hosts lists.

## How to Build the APK
### Option 1: Android Studio (Windows / macOS / Linux)
1. Open the `AD` folder in **Android Studio**.
2. Wait for Gradle Sync to finish (uses Gradle 8.9, AGP 8.7.3, Kotlin 2.0.21, JDK 17).
3. Click **Build > Build Bundle(s) / APK(s) > Build APK(s)**.
4. Install `app/build/outputs/apk/debug/app-debug.apk` on your Android phone.

### Option 2: GitHub Actions (No Android Studio Needed)
1. Push this folder to a GitHub repository.
2. Open the **Actions** tab -> **Build PureShield Android APK** -> **Run workflow**.
3. Download the generated `PureShield-debug-apk` artifact and install it on your phone.

# BeSafe — Android Ad & Sexual Content Blocker

BeSafe is a native Kotlin Android application (Android 8.0+ / API 26–35) with a true deep dark UI (`#05070B`) that blocks system-wide ads and sexual/adult content without requiring root access — **working whether VPN is ON or OFF**.

## 3-Layer Protection (Works With VPN ON or OFF)
1. **OS Private DNS (VPN-Free 24/7)**: One-tap setup for `family.adguard-dns.com` to block ads, trackers, and sexual sites + force SafeSearch across all apps and browsers even when VPN is OFF or another VPN is running.
2. **Browser Search & Popup Guard (`ContentGuardAccessibilityService`)**: Works independently of VPN to block explicit sexual searches, adult URLs, custom blocked domains, and popup ad redirects across Chrome, Samsung Internet, Firefox, Brave, Edge, YouTube, Reddit, Facebook, and Telegram.
3. **Local VPN DNS Filter (`ShieldVpnService`)**: Routes only DNS queries (`10.111.222.1/32` & `fd00:111:222::1/128`), blocks ad SDKs/adult domains/DoH bypasses, logs real-time DNS activity, and forwards allowed lookups to Family-Safe upstream DNS.
4. **PIN Lock & Uninstall Protection (`ShieldDeviceAdminReceiver`)**: Protects stopping filters, changing DNS settings, or uninstalling BeSafe.

## How to Build the APK
Run `.\gradlew.bat assembleDebug` (Windows) or `./gradlew assembleDebug` (Linux/macOS) with JDK 17 and Android SDK 35, or open the project in Android Studio.

# Keep Android VPN / Accessibility / DeviceAdmin entry points
-keep class com.pureshield.blocker.vpn.ShieldVpnService { *; }
-keep class com.pureshield.blocker.guard.ContentGuardAccessibilityService { *; }
-keep class com.pureshield.blocker.guard.ShieldDeviceAdminReceiver { *; }
-keep class com.pureshield.blocker.receiver.BootReceiver { *; }

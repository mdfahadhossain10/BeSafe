# Keep Android entry points & ViewModels
-keep class com.pureshield.blocker.PureShieldApp { *; }
-keep class com.pureshield.blocker.MainActivity { *; }
-keep class com.pureshield.blocker.ui.BlockedOverlayActivity { *; }
-keep class com.pureshield.blocker.ui.ShieldViewModel { *; }
-keep class com.pureshield.blocker.vpn.ShieldVpnService { *; }
-keep class com.pureshield.blocker.guard.ContentGuardAccessibilityService { *; }
-keep class com.pureshield.blocker.guard.ShieldDeviceAdminReceiver { *; }
-keep class com.pureshield.blocker.receiver.BootReceiver { *; }
-keepclassmembers class * extends androidx.lifecycle.AndroidViewModel {
    public <init>(android.app.Application);
}

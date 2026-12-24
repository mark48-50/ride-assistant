# React Native and Lottie use reflection for bridge and model discovery.
-keep class com.example.rideassistant.RideControlsPackage { *; }
-keep class com.example.rideassistant.RideControlsPackage$RideControls { *; }
-keep class com.example.rideassistant.RideLottieIconManager { *; }
-keep class com.example.rideassistant.RideSpeedGaugeManager { *; }
-keep class com.facebook.react.bridge.** { *; }
-keep class com.facebook.react.uimanager.** { *; }
-keep class com.facebook.react.devsupport.CxxInspectorPackagerConnection { *; }
-keep class com.airbnb.lottie.model.** { *; }
-keepattributes RuntimeVisibleAnnotations,Signature,InnerClasses,EnclosingMethod

# Keep detailed exception messages and stack traces out of production logcat.
# The gate records only a timestamp in app-private preferences.
-assumenosideeffects class android.util.Log {
    public static *** d(...);
    public static *** e(...);
    public static *** i(...);
    public static *** v(...);
    public static *** w(...);
    public static *** wtf(...);
}

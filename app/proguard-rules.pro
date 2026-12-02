# Keep Room, Firebase Firestore models, Serialization, and Credential Manager classes safe under R8
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*

-keep class com.example.data.local.** { *; }
-keep class com.example.data.remote.** { *; }
-keep class com.example.ai.** { *; }
-keep class com.example.ui.navigation.** { *; }

-keepclassmembers class * {
    @androidx.annotation.Keep *;
}
-keep @androidx.annotation.Keep class * { *; }

-keepclassmembers class * extends androidx.room.RoomDatabase {
    *;
}
-dontwarn org.slf4j.**
-dontwarn java.lang.instrument.**

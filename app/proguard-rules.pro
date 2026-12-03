# JNA crea proxies de las interfaces nativas por reflexión y llama a callbacks desde código nativo.
-keep class com.sun.jna.** { *; }
-keep interface com.sun.jna.** { *; }
-keep class * implements com.sun.jna.** { *; }
-keep interface com.gucodero.avdtoolbox.platform.** { *; }
-keep class com.gucodero.avdtoolbox.platform.** { *; }
# La bandeja nativa (ComposeNativeTray y sus dependencias) usa JNI y JNA.
-keep class com.kdroid.** { *; }
-keep class io.github.kdroidfilter.** { *; }
-dontwarn com.sun.jna.**
-dontwarn com.kdroid.**
-dontwarn io.github.kdroidfilter.**
-dontwarn org.slf4j.**

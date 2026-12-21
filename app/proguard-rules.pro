# Regras R8/ProGuard para Energia EX2 (Android 9 / IHU629G)
# Objetivo: manter o APK em um único classes.dex compacto (sem classes2.dex),
# preservando todos os pontos de entrada do Android e as chamadas de reflexão ao ECARX.

-dontwarn android.car.**
-dontwarn com.ecarx.**
-dontwarn com.flyme.**
-dontwarn com.geely.**

-keep class android.car.** { *; }
-keep class com.ecarx.** { *; }

# Componentes declarados no AndroidManifest.xml
-keep class com.energiaex2.app.MainActivity { *; }
-keep class com.energiaex2.app.data.RecorderService { *; }
-keep class com.energiaex2.app.data.BootReceiver { *; }
-keep class androidx.core.app.CoreComponentFactory { *; }
-keep class androidx.startup.InitializationProvider { *; }
-keep class * implements androidx.startup.Initializer { *; }

# Preserva nomes de arquivo e linhas em stacktraces de crash (DiagLogger)
-keepattributes SourceFile,LineNumberTable

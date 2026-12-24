-keepattributes *Annotation*, InnerClasses
-keep,includedescriptorclasses class dev.jotnar.materialisland.**$$serializer { *; }
-keepclassmembers class dev.jotnar.materialisland.** { *** Companion; }
-keepclasseswithmembers class dev.jotnar.materialisland.** { kotlinx.serialization.KSerializer serializer(...); }
# Reflexión sobre APIs ocultas de ViewTreeObserver (región táctil del overlay)
-keep class android.view.ViewTreeObserver$** { *; }
-keep class org.lsposed.hiddenapibypass.** { *; }
# Room crea las bases de datos por reflexión (<Nombre>_Impl). La WorkManager 2.7 que trae
# play-services-ads no incluye esta regla, y sin ella la variante play se cierra al abrir.
-keep class * extends androidx.room.RoomDatabase { <init>(); }
# LSPosed 模塊入口由 assets/xposed_init 按類名反射載入，release 混淆不可改名/刪除。
-keep class dev.jotnar.materialisland.xposed.ModuleEntry { *; }
-keep class dev.jotnar.materialisland.xposed.ModuleEntry$* { *; }

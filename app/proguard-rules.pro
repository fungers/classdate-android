# 轻微瘦身模式：只删除第三方库中未使用的死代码和无用资源，不改名、不混淆
-dontobfuscate

# 完整保留本应用全部业务代码（界面、ViewModel、Room数据库、提醒服务、广播、同步、网络）
-keep class com.zhixing.timetable.** { *; }

# 额外保护 Room 底座与迁移类
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class * { *; }
-keep class * extends androidx.room.migration.Migration

# 保留注解、泛型签名与源码行号，出问题时堆栈清晰可读
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,SourceFile,LineNumberTable

# 第三方网络与 HTML 解析库可选依赖的常规告警抑制
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.jsoup.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# 1.12.4 开启 R8 后的保留规则

# XML 里按类名反射注入的自定义 View
-keepclasseswithmembers class * extends android.view.View {
    public <init>(android.content.Context, android.util.AttributeSet);
    public <init>(android.content.Context, android.util.AttributeSet, int);
}
# 四大组件与入口
-keep public class * extends android.app.Activity
-keep public class * extends android.app.Application
-keep public class * extends android.app.Service
-keep public class * extends android.content.BroadcastReceiver
-keep public class * extends android.content.ContentProvider
-keep public class * extends androidx.fragment.app.Fragment
# 布局里声明的动画 / 引擎类
-keep class * extends android.animation.Animator { *; }
# 带密码 zip字体包解压（zip4j 内部有反射）
-keep class net.lingala.zip4j.** { *; }
-dontwarn net.lingala.zip4j.**
# 保留序列化用到的数据类字段名（日志与调试可读性）
-keepclassmembers class com.mori.notebook.data.** { <fields>; }

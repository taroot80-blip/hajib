# R8: تشويش أسماء الأصناف والدوال وتقليص ما لا يُستعمل.
-repackageclasses ''
-allowaccessmodification
-renamesourcefileattribute x
-keepattributes SourceFile,LineNumberTable

# جسر الواجهة: تبقى أسماء دوال H كما هي لتناديها الصفحة
-keepclassmembers class * { @android.webkit.JavascriptInterface <methods>; }

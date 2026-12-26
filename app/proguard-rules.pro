# widgets start their taps by class name, Glance's own rule leaves out the constructor
-keepclassmembers class * implements androidx.glance.appwidget.action.ActionCallback { <init>(); }

# JLaTeXMath looks these up by name: \newcommand, Greek and Cyrillic letters in formulas
-keep class org.scilab.forge.jlatexmath.NewCommandMacro { *; }
# read by HiddenLetters
-keep class org.scilab.forge.jlatexmath.FontInfo { *; }
-keep class * implements org.scilab.forge.jlatexmath.AlphabetRegistration { <init>(); }

# R8 picks a different parameter type here on Linux and macOS, then F-Droid can not reproduce the APK
-keepclassmembers,allowshrinking,allowobfuscation class kotlinx.coroutines.flow.FlowKt__LimitKt { *** *emitAbort*(...); }

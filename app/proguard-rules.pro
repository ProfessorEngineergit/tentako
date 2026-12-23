# widgets start their taps by class name, Glance's own rule leaves out the constructor
-keepclassmembers class * implements androidx.glance.appwidget.action.ActionCallback { <init>(); }

# JLaTeXMath looks these up by name: \newcommand, Greek and Cyrillic letters in formulas
-keep class org.scilab.forge.jlatexmath.NewCommandMacro { *; }
-keep class * implements org.scilab.forge.jlatexmath.AlphabetRegistration { <init>(); }

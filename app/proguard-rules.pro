# Saved data uses class and enum names, and updates must keep reading it: rename nothing.
-dontobfuscate
-keep class dev.focaryn.** { *; }
-keep class rikka.** { *; }
-keep class moe.shizuku.** { *; }
-dontwarn rikka.**
-dontwarn moe.shizuku.**

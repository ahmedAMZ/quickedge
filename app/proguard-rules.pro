# Names are kept (no obfuscation): only unused code and resources are removed.
-dontobfuscate

# The root helper is started by name through app_process (CLASSPATH=<apk> app_process ... com.quickedge.RootMain)
-keep class com.quickedge.RootMain { *; }
-keep class com.quickedge.RootMain$* { *; }

-dontwarn kotlin.**

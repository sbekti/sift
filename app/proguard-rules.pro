# smbj's event bus (mbassador) finds @Handler methods and creates its own dispatch classes by
# reflection, by constructor signature. Without these rules a release build fails to log in.
-keepclassmembers class * {
    @net.engio.mbassy.listener.Handler *;
}
-keep class net.engio.mbassy.** { *; }

# Optional parts of smbj and mbassador that Android lacks: Kerberos (GSS-API) and EL filters.
-dontwarn javax.el.**
-dontwarn org.ietf.jgss.**

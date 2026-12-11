# App models & core packages
-keep class com.hghubx.studio.model.** { *; }
-keep class com.hghubx.studio.core.** { *; }

# BouncyCastle Ed25519 signing/verification & RFC8032 curve tables
-keep class org.bouncycastle.crypto.params.Ed25519* { *; }
-keep class org.bouncycastle.crypto.signers.Ed25519Signer { *; }
-keep class org.bouncycastle.math.ec.rfc8032.** { *; }
-dontwarn org.bouncycastle.**

# OkHttp & Okio
-dontwarn javax.annotation.**
-dontwarn org.codehaus.mojo.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn org.bouncycastle.jsse.**
-dontwarn okhttp3.**
-dontwarn okio.**

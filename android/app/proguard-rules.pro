# JSch carga por nombre (Class.forName) casi todo lo que usa: intercambio de claves (DHEC256, DHGEX256…), cifrados, HMAC y
# firmas (jce.*), autenticación (UserAuthPublicKey) y compresión, según los textos de su configuración. R8 no puede verlo
# y su fallo solo aparecería al conectar en la versión publicada; por eso se conserva entera.
-keep class com.jcraft.jsch.** { *; }
-dontwarn com.jcraft.jsch.**
-dontwarn org.slf4j.**
-dontwarn org.apache.logging.**
-dontwarn org.bouncycastle.**
-dontwarn org.ietf.jgss.**
-dontwarn org.newsclub.**
-dontwarn com.sun.jna.**

# Para que un informe de cierre diga la línea; los nombres se traducen con mapping.txt
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute Bazar

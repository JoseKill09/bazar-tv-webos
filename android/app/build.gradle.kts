import java.security.KeyFactory
import java.security.interfaces.ECPublicKey
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "tv.bazar.android"
    compileSdk = 35
    defaultConfig {
        applicationId = "tv.bazar.android"
        minSdk = 26
        targetSdk = 35
        versionCode = 15
        versionName = "1.0"
    }
    defaultConfig { resourceConfigurations += listOf("en", "es", "it", "fr") }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (System.getenv("FIRMA_CLAVE") != null) signingConfig = signingConfigs.create("propia") {
                storeFile = file("/firma/bazar-tv.jks"); storePassword = System.getenv("FIRMA_CLAVE"); keyAlias = "bazar-tv"; keyPassword = System.getenv("FIRMA_CLAVE")
            }
        }
        // Como la final, pero con Bazar TV dentro (src/prueba/assets) y otro nombre, para probar sin depender de GitHub
        create("prueba") { initWith(getByName("release")); applicationIdSuffix = ".prueba"; versionNameSuffix = "-prueba"; signingConfig = signingConfigs.getByName("debug"); matchingFallbacks += "release" }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    packaging { resources.excludes += setOf("META-INF/*.version", "META-INF/versions/**", "kotlin/**", "DebugProbesKt.bin") }
    testOptions { unitTests { isIncludeAndroidResources = true } }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("com.github.mwiede:jsch:0.2.21")                      // SSH con ssh-rsa, que es lo que entienden las teles
    implementation("io.coil-kt:coil-compose:2.7.0")                     // iconos y capturas de las apps
    implementation("io.coil-kt:coil-svg:2.7.0")
    implementation("com.caverock:androidsvg-aar:1.4")                    // ya venía con coil-svg; se usa directo para apagar las entidades internas del SVG
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")       // leer el QR sin servicios de Google
    implementation("androidx.work:work-runtime-ktx:2.9.1")                // el trabajo periódico de los avisos: sin alarmas exactas ni servicios permanentes
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    testImplementation("junit:junit:4.13.2")
    testImplementation("androidx.work:work-testing:2.9.1")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation(platform("androidx.compose:compose-bom:2024.12.01"))
    testImplementation("androidx.compose.ui:ui-test-junit4")
}

// Una versión final sin llaves públicas (o con llaves que no sirven) no podría comprobar ninguna actualización: no se construye
val exigeLlaves = tasks.register("exigeLlaves") {
    val f = file("src/main/assets/llaves-publicas.json")
    doLast {
        @Suppress("UNCHECKED_CAST") val l = ((groovy.json.JsonSlurper().parse(f) as Map<String, Any?>)["llaves"] as? List<String>).orEmpty()
        val buenas = l.count { k -> try { (KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(k))) as ECPublicKey).params.order.bitLength() == 256 } catch (e: Exception) { false } }
        if (buenas == 0) throw GradleException("app/src/main/assets/llaves-publicas.json no tiene ninguna llave pública ECDSA P-256 válida: la versión final no podría comprobar actualizaciones. Pon las llaves del dueño antes de construir.")
    }
}
tasks.matching { it.name in setOf("assembleRelease", "bundleRelease", "packageRelease") }.configureEach { dependsOn(exigeLlaves) }

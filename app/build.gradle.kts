plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.paparazzi)
}

// A chave fica fora do repositório. Sem ela, o APK de release sai sem assinatura.
val keystorePath: String? = System.getenv("FIN_KEYSTORE")

android {
    namespace = "com.invisia.financeiro"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.invisia.financeiro"
        minSdk = 26
        targetSdk = 36
        versionCode = 7
        versionName = "0.6.0"
    }
    signingConfigs {
        if (keystorePath != null) create("release") {
            storeFile = file(keystorePath)
            storePassword = System.getenv("FIN_KEY_PASS")
            keyAlias = "financeiro"
            keyPassword = System.getenv("FIN_KEY_PASS")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("release")
        }
    }
    buildFeatures { compose = true }
    // O teste do véu monta um painel de verdade, que precisa dos textos do Material.
    testOptions { unitTests.isIncludeAndroidResources = true }
    // As fotos usam pessoas dos cenários.
    sourceSets["test"].kotlin.srcDir("../engine/src/cenarios/kotlin")
    // Os textos das licenças (a do app, Apache 2.0, a da letra e os avisos das bibliotecas) vão dentro do APK. A tela Licenças abre cada um.
    sourceSets["main"].assets.srcDir("../licenses")
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation(project(":engine"))
    implementation(project(":ledger"))
    implementation(project(":export"))
    implementation(libs.work.runtime)
    implementation(libs.biometric)
    // A biometria traz uma versão antiga, que não convive com os pedidos de arquivo e de permissão.
    implementation(libs.fragment)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.icons)
    implementation(libs.compose.tooling.preview)
    implementation(libs.core.ktx)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.viewmodel)
    implementation(libs.lifecycle.runtime)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.test.core)
    // Toque de verdade nas telas, na própria máquina: as fotos não dizem se um botão responde.
    testImplementation(libs.compose.ui.test)
}

// As fotos das telas: o Paparazzi estável (1.3.5) desenha até o Android 14 e quebra ao encontrar as classes do 16.
// Só nos testes, o Android que ele enxerga é o 14. O app continua compilado com o 16.
val android14: FileCollection = configurations.detachedConfiguration(dependencies.create(files(androidComponents.sdkComponents.sdkDirectory.map { it.file("platforms/android-34/android.jar") }))).incoming.artifactView {
    attributes { attribute(Attribute.of("artifactType", String::class.java), "android-mockable-jar"); attribute(Attribute.of("returnDefaultValues", Boolean::class.javaObjectType), false) }
}.files
tasks.withType<Test>().configureEach {
    inputs.files(android14)
    doFirst { classpath = classpath.filter { !it.name.startsWith("android-36") && it.name != "android.jar" } + android14 }
}

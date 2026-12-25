plugins { alias(libs.plugins.kotlin.jvm) }

kotlin {
    jvmToolchain(17)
    // A bancada de cenários serve aos testes do motor e da planilha.
    sourceSets["test"].kotlin.srcDir("../engine/src/cenarios/kotlin")
}

dependencies {
    implementation(project(":engine"))
    testImplementation(libs.junit)
}

tasks.test { System.getProperty("planilha.saida")?.let { systemProperty("planilha.saida", it) } }

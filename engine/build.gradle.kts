plugins { alias(libs.plugins.kotlin.jvm) }

kotlin {
    jvmToolchain(17)
    // A bancada de cenários serve aos testes do motor e da planilha.
    sourceSets["test"].kotlin.srcDir("src/cenarios/kotlin")
}

dependencies { testImplementation(libs.junit) }

// Mudou um cenário, os testes rodam de novo.
tasks.test { inputs.dir("../cenarios") }

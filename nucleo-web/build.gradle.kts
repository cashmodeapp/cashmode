import org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsRootExtension

plugins { alias(libs.plugins.kotlin.multiplatform) }

rootProject.plugins.withType<org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsRootPlugin> {
    rootProject.extensions.getByType<NodeJsRootExtension>().download = false
}

// O mesmo motor do Android, arquivo por arquivo. Nada de cálculo é reescrito aqui.
kotlin {
    js(IR) {
        moduleName = "nucleo"
        useEsModules()
        nodejs()
        binaries.executable()
    }
    sourceSets["jsMain"].kotlin.srcDirs("src/datas/kotlin", "../engine/src/main/kotlin", "../engine/src/cenarios/kotlin")
}

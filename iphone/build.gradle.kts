plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.compose)
}

/*
 * O app do iPhone. As telas, o motor e a planilha são os arquivos do Android, copiados sem mudar uma linha.
 * Aqui só mora o que fica embaixo deles: src/pecas imita o pouco de Compose e de Java que eles chamam, gerando HTML;
 * src/jsMain tem o que no Android é do aparelho (gravar, compartilhar, o bloco de Hoje).
 */
val comuns = tasks.register<Sync>("copiarComuns") {
    val telas = listOf("Words", "Nav", "Light", "Headline", "Gesture", "LineRows", "TodayScreen", "ComingScreen", "MonthScreen", "PlanScreen", "AccountScreens", "EntryPanel", "Lack", "Pieces", "OldParts", "Catalog", "Subscriptions", "CountScreen", "BankPanels", "PlannedPanel", "AccountPanel", "FixedScreens", "SettingsScreens", "Triage", "Meet", "Glyphs", "Eye", "Import")
    from("../engine/src/main/kotlin")
    from("../export/src/main/kotlin")
    from("../nucleo-web/src/datas/kotlin") { into("datas") }
    from("../nucleo-web/src/jsMain/kotlin") { include("Livro.kt"); into("livro") }
    from("../app/src/main/kotlin/com/invisia/financeiro/app/ui") { include(telas.map { "$it.kt" }); into("telas") }
    into(layout.buildDirectory.dir("comuns"))
}

kotlin {
    js(IR) {
        moduleName = "app"
        useEsModules()
        nodejs()
        binaries.executable()
    }
    sourceSets["jsMain"].kotlin.srcDirs(comuns, "src/pecas/kotlin")
    sourceSets["jsMain"].dependencies { implementation(libs.compose.runtime.web); implementation(libs.coroutines.core) }
}

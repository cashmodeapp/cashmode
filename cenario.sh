#!/usr/bin/env bash
# Roda um cenário sem o Gradle: ./cenario.sh cenarios/nome.txt [ano pasta-de-saida]
# Antes, uma vez: ./gradlew :export:testClasses
set -euo pipefail
raiz="$(cd "$(dirname "$0")" && pwd)"
java_bin="${JAVA_HOME:-$HOME/apps/jdk-17}/bin/java"
stdlib="$(find "$HOME/.gradle/caches/modules-2" -name 'kotlin-stdlib-2.0.21.jar' | head -1)"
exec "$java_bin" -cp "$raiz/engine/build/classes/kotlin/main:$raiz/export/build/classes/kotlin/main:$raiz/export/build/classes/kotlin/test:$stdlib" com.invisia.financeiro.export.ScenarioMainKt "$@"

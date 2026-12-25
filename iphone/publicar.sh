#!/usr/bin/env bash
# Publica o app do iPhone no GitHub Pages, em um repositório público que só tem o app pronto.
# Uso: iphone/publicar.sh            monta, prova e publica o que está em main
#      iphone/publicar.sh --voltar   volta para a publicação anterior (pode repetir: cada vez volta mais uma)
#      PUBLICO=dono/repositorio iphone/publicar.sh --fora-da-organizacao
#                                    publica em repositório que não é da organização, como o do endereço antigo
# O destino aparece antes de qualquer coisa ser montada ou enviada. Publicar troca TODOS os arquivos do repositório de destino:
# por isso, sem --fora-da-organizacao, só vale repositório da organização do Cash Mode (Home.ORG).
set -euo pipefail
cd "$(dirname "$(readlink -f "$0")")/.."

# A casa do Cash Mode no GitHub sai da mesma constante que as telas usam (Home.ORG). Mudou o nome da organização, muda só lá.
ORG=$(sed -n 's/.*const val ORG = "\(.*\)".*/\1/p' app/src/main/kotlin/com/invisia/financeiro/app/ui/SettingsScreens.kt)
[[ "$ORG" =~ ^[A-Za-z0-9-]+$ ]] || { echo "Não achei a organização (Home.ORG) em SettingsScreens.kt."; exit 1; }
voltar=0; fora=0
for a in "$@"; do case "$a" in --voltar) voltar=1 ;; --fora-da-organizacao) fora=1 ;; *) echo "Não conheço $a."; sed -n '3,8p' "$0"; exit 1 ;; esac; done
# O repositório "<organização>.github.io" é servido na raiz do endereço https://<organização>.github.io/
publico="${PUBLICO:-$ORG/$ORG.github.io}"
# Quem assina a publicação é o estúdio, com o endereço que o GitHub oferece para não mostrar o e-mail de ninguém.
# Nada vem deste computador: nem o nome de quem fez o último commit, nem o nome da máquina.
autor="Invisia Studio"; email="$ORG@users.noreply.github.com"

[[ "$publico" =~ ^[A-Za-z0-9-]+/[A-Za-z0-9][A-Za-z0-9._-]*$ ]] || { echo "PUBLICO precisa ser dono/repositorio. Veio: $publico"; exit 1; }
dono="${publico%%/*}"; nome="${publico#*/}"
case "$nome" in
  *.github.io) endereco="https://$nome/" ;;
  *) endereco="https://$(printf %s "$dono" | tr '[:upper:]' '[:lower:]').github.io/$nome/" ;;
esac

# Um nome trocado em PUBLICO substituiria todos os arquivos de outro repositório. Fora da organização, só pedindo com todas as letras.
if [ "${dono,,}" != "${ORG,,}" ] && [ "$fora" != 1 ]; then
  echo "Destino fora da organização $ORG: $publico"
  echo "Publicar ali troca todos os arquivos daquele repositório. Se é isso mesmo, repita com --fora-da-organizacao."
  exit 1
fi
echo "Destino: github.com/$publico, servido em $endereco$([ "${dono,,}" = "${ORG,,}" ] || echo "  (FORA da organização $ORG)")"

gh repo view "$publico" --json visibility -q .visibility >/dev/null 2>&1 || { echo "O repositório $publico não existe ou não está ao alcance desta conta. Quem cria é o dono do projeto: gh repo create $publico --public"; exit 1; }
tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT
git clone -q "https://github.com/$publico.git" "$tmp/repo" 2>/dev/null || { echo "Não consegui baixar $publico."; exit 1; }
# Sempre a partir do que está publicado em main, seja qual for o ramo que o repositório abre por padrão. Repositório vazio começa do zero.
git -C "$tmp/repo" checkout -q -B main origin/main 2>/dev/null || git -C "$tmp/repo" checkout -q -B main

# Troca tudo o que está publicado pelo conteúdo de uma pasta, ou de uma publicação antiga.
limpa() { find "$tmp/repo" -mindepth 1 -maxdepth 1 ! -name .git -exec rm -rf {} +; }

if [ "$voltar" = 1 ]; then
  cd "$tmp/repo"
  # Se a publicação de agora já é uma volta, ela diz de qual publicação saiu: a próxima volta parte de lá, e não dela mesma.
  # Sem isso, voltar duas vezes traria de novo a versão de que se quis sair.
  base=$(git log -1 --format=%B 2>/dev/null | sed -n 's/^Saiu de: \([0-9a-f]\{40\}\)$/\1/p' || true)
  [ -n "$base" ] || base=$(git rev-parse -q --verify HEAD) || { echo "Ainda não há publicação."; exit 1; }
  alvo=$(git rev-parse -q --verify "$base~1") || { echo "Não há publicação anterior."; exit 1; }
  limpa; git checkout -q "$alvo" -- .
  msg="Volta para a publicação anterior: $(git log -1 --format=%s "$alvo" | sed 's/^Volta para a publicação anterior: //')"$'\n\n'"Saiu de: $alvo"
else
  [ -z "$(git status --porcelain)" ] && [ "$(git rev-parse HEAD)" = "$(git rev-parse origin/main)" ] || { echo "Antes, envie as mudanças com ./subir.sh."; exit 1; }
  ./gradlew -q :iphone:compileProductionExecutableKotlinJs
  python3 iphone/montar.py "$tmp/site"
  node iphone/teste/app.mjs "$tmp/site"
  msg="Versão $(sed -n 's/.*VERSION = "\(.*\)".*/\1/p' iphone/src/jsMain/kotlin/Main.kt)"
  cd "$tmp/repo"; limpa; cp -a "$tmp/site/." .
fi

git add -A
git diff --cached --quiet && { echo "Nada mudou: o que está publicado já é isto."; exit 0; }
# Autor e quem grava são fixos, mesmo que o Git deste computador diga outra coisa.
GIT_AUTHOR_NAME="$autor" GIT_AUTHOR_EMAIL="$email" GIT_COMMITTER_NAME="$autor" GIT_COMMITTER_EMAIL="$email" git commit -q -m "$msg"
git push -q origin main
gh api "repos/$publico/pages" >/dev/null 2>&1 || gh api -X POST "repos/$publico/pages" -f 'source[branch]=main' -f 'source[path]=/' >/dev/null
echo "Enviado para github.com/$publico. Em um ou dois minutos: $endereco"

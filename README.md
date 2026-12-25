# Cash Mode

**Quanto dá para gastar hoje?** Você conta o que tem, o que entra e o que vence. O Cash Mode faz a conta e mostra um valor para o dia.

- Grátis e sem anúncio.
- Sem cadastro e sem ligar banco nenhum.
- Os dados ficam só no seu aparelho. No Android, o app nem tem permissão de internet.
- Código aberto, com a licença GPL-3.0.

O Cash Mode não é banco e não movimenta dinheiro. É para maiores de 18 anos.

## Instalar

### Android

Precisa de Android 8 ou mais novo.

1. Abra a [página de versões](https://github.com/cashmodeapp/cashmode/releases) e baixe o arquivo `.apk` da versão mais nova.
2. Toque no arquivo baixado. Se o Android pedir, permita instalar apps dessa origem.
3. O Play Protect pode avisar que não conhece o desenvolvedor. Escolha instalar mesmo assim.

Para atualizar, instale a versão nova por cima. O que você anotou continua lá.

### iPhone

1. No **Safari**, abra <https://cashmodeapp.github.io/>.
2. Toque em **Compartilhar** e depois em **Adicionar à Tela de Início**.
3. Abra sempre pelo ícone do Cash Mode. É ali que seus dados ficam guardados.

Depois de instalado, funciona sem internet.

### Cuide dos seus dados

Os dados só existem no aparelho. Desinstalar o app, ou apagar o ícone no iPhone, apaga tudo. Em **Ajustes**, toque em **Salvar uma cópia** de vez em quando. Para trocar de celular, instale o app no novo e toque em **Trazer minha cópia**. Por enquanto, a cópia de um Android só abre em outro Android, e a de um iPhone, em outro iPhone.

## Como o valor do dia é calculado

1. Soma o que você tem e o que entra com certeza antes da próxima renda.
2. Tira contas, faturas e o que você já comprou no cartão.
3. Divide pelos dias que faltam.

Se o período seguinte for mais apertado, o app já guarda um pouco. Na tela inicial, **Ver a conta** mostra os números, linha por linha.

## Compilar

Precisa de JDK 17 e do Android SDK 36 (as fotos das telas usam também a plataforma 34). O app do iPhone precisa também de Node (testado com o 26) e de Python 3.

```bash
export ANDROID_HOME=/caminho/do/Android/Sdk

# Testes do cálculo, do banco de dados, da planilha e das telas
./gradlew :engine:test :export:test :ledger:testDebugUnitTest :app:testDebugUnitTest

# APK. Sem chave, sai sem assinatura, em app/build/outputs/apk/release/app-release-unsigned.apk
./gradlew :app:assembleRelease

# App do iPhone (uma página que se instala), montado em uma pasta vazia
./gradlew :iphone:compileProductionExecutableKotlinJs
python3 iphone/montar.py /caminho/de/uma/pasta/vazia
```

Para assinar o APK, ponha no ambiente `FIN_KEYSTORE` (o caminho da sua chave) e `FIN_KEY_PASS` (a senha) antes de compilar. Um APK assinado por você não atualiza por cima do oficial, porque a assinatura é outra: o Android pede para desinstalar antes, e isso apaga os dados. Salve uma cópia primeiro.

## Como é feito

| Pasta | O que tem |
|---|---|
| `engine/` | Todo número do app: valor do dia, faturas, parcelas, plano. Kotlin puro, com testes |
| `ledger/` | O livro guardado no Android (Room), com histórico e cópia de segurança |
| `export/` | Planilha (.xlsx e .csv) e a leitura do extrato do banco (OFX e CSV) |
| `app/` | As telas, em Jetpack Compose. As fotos das telas ficam em `app/src/test/snapshots` |
| `iphone/` | O app do iPhone: as mesmas telas e o mesmo cálculo, compilados para o navegador |
| `nucleo-web/` | O cálculo compilado para JavaScript, conferido com os mesmos cenários e com provas de datas e de gravação |
| `cenarios/` | Vidas financeiras inventadas, com os valores calculados por fora do app. Cada uma vira teste |

Regras do código: dinheiro sempre em centavos; nenhuma tela faz conta; apagar um lançamento deixa rastro e pode ser desfeito (só **Apagar tudo** não tem volta); o banco de dados só muda com migração escrita e testada.

As pessoas e os valores dos cenários, dos testes e das fotos são inventados. Alguns comentários citam uma pasta `docs/`: são anotações internas de projeto, que não acompanham o código.

## Relatar um problema

Abra um relato em <https://github.com/cashmodeapp/cashmode/issues>. Diga o aparelho, a versão do app (em Ajustes, Sobre) e o que você fez até o problema aparecer. Não mande seus valores de verdade nem a sua cópia: troque por números de exemplo.

Achou um cálculo errado? Escreva o caso no formato de [`cenarios/LEIAME.md`](cenarios/LEIAME.md), com o valor certo. Ele vira teste.

Achou uma falha de segurança? Não descreva em público. Use **Report a vulnerability**, na aba **Security** da página do projeto. Se a opção não aparecer, abra um relato curto pedindo um canal privado, sem os detalhes.

## Licença

O código segue a [GPL-3.0](LICENSE): qualquer pessoa pode usar, estudar e modificar; quem distribuir uma versão modificada mantém a mesma licença e o código aberto.

A letra Archivo segue a SIL Open Font License 1.1. Kotlin, Compose e AndroidX seguem a licença Apache 2.0. Os textos completos e os avisos de cada biblioteca estão em [`licenses/`](licenses) e dentro do app, em Ajustes, Sobre, Licenças.

Feito pela Invisia Studio.

# Versões e distribuição do Vibrancy

## Numeração

| Canal | Nome apresentado | Próximas versões | Pasta local |
| --- | --- | --- | --- |
| Beta de teste | Vibrancy 0.13.9.b.1 | 0.13.9.b.2 e seguintes | Beta-teste |
| Oficial estável | Versões com três componentes | 0.13.9, 0.14.0 e seguintes | Oficial-release |

As novas versões beta têm o formato `major.minor.patch.b.N`, e as versões estáveis usam `major.minor.patch`. As betas históricas de três componentes, como 0.12.0 e 0.13.0, conservam sua classificação e permanecem em Beta-teste.

O sufixo `.b.N` identifica uma rodada de teste de uma beta. Por exemplo, `0.13.9.b.1` é a primeira rodada da beta `0.13.9` e usa a pasta `Beta-teste`.

A versão oficial pode promover o mesmo conjunto de funcionalidades aprovado na beta. O número com três componentes identifica essa promoção. A decisão de publicar uma versão oficial cabe ao responsável pelo projeto.

## APKs locais

Todos os APKs disponíveis quando esta organização foi criada foram classificados como testes. Os arquivos históricos de três componentes conservaram seu nome e seus bytes e foram movidos para Beta-teste. O inventário nessa pasta registra os caminhos anteriores, os destinos e seus SHA-256.

A antiga 0.13-beta foi recompilada como 0.13.1 para que o nome do arquivo, os metadados Android e os Ajustes mostrem a mesma versão. O pacote e o certificado de atualização são os mesmos. O original foi preservado em Beta-teste/Histórico/NoteMe-0.13.1.apk. Esse original conserva a versão interna 0.13-beta e serve como referência histórica. A build para instalar está diretamente em Beta-teste/NoteMe-0.13.1.apk.

As cópias idênticas encontradas durante a organização foram consolidadas após verificar seu SHA-256. Cada caminho original consta no inventário.

## Gerar uma build

Defina versionName e versionCode em app/build.gradle.kts e execute o comando abaixo.

```sh
./gradlew testDebugUnitTest lintDebug packageUpdate
```

A tarefa packageUpdate valida a versão e seleciona a pasta pelo sufixo. Exemplos de saída são Beta-teste/Vibrancy-0.13.9.b.1.apk e Oficial-release/Vibrancy-0.13.9.apk. As duas pastas são ignoradas pelo Git. Os APKs anteriores à troca de nome conservam o prefixo NoteMe. O APK intermediário do Gradle continua sendo gerado em app/build/outputs/apk/debug/app-debug.apk.

versionCode é um contador interno do Android e deve aumentar a cada atualização entregue, inclusive ao promover uma beta para oficial. Ele é independente do nome exibido. A beta 0.13.1 usa versionCode 30.

Alterar somente o nome do arquivo conserva a versão mostrada pelo Android. Para alinhar os Ajustes e os metadados ao novo número, é necessário recompilar e assinar. A numeração oficial também exige avaliar a assinatura e a configuração de distribuição. A tarefa atual gera a build de depuração do projeto.

## GitHub

As releases beta usam o identificador Pre-release do GitHub e Preview no título, por exemplo Vibrancy 0.13.9.b.1 — Preview. A tag acompanha o número, como v0.13.9.b.1. As versões históricas 0.12.1 e 0.13.0 também são previews, preservando suas tags e seus arquivos publicados.

Novas versões oficiais usam três componentes, como Vibrancy 0.13.9 e tag v0.13.9. A promoção é feita após aprovação. Os links de download dos previews apontam para a tag correspondente ou para a lista de releases.

O identificador Android do aplicativo é com.local.notedesk.android. Esse identificador, o certificado e o versionCode permitem atualizar uma instalação. A classificação Preview no GitHub apresenta o canal ao público.

Evidências transitórias de testes, análises e capturas ficam em `Temporario/`, ignorada pelo Git. As builds ficam em `Beta-teste/` ou `Oficial-release/`.

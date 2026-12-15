# Versões e distribuição do Vibrancy

## Numeração

| Canal | Nome apresentado | Próximas versões | Pasta local |
| --- | --- | --- | --- |
| Beta de teste | Vibrancy 0.13.9.b.3 | Rodadas seguintes sob aprovação | Beta-teste |
| Oficial estável | Versões com três componentes | 0.13.9, 0.14.0 e seguintes | Oficial-release |

As novas versões beta têm o formato `major.minor.patch.b.N`, e as versões estáveis usam `major.minor.patch`. As betas históricas de três componentes, como 0.12.0 e 0.13.0, conservam sua classificação e permanecem em Beta-teste.

O sufixo `.b.N` identifica uma rodada de teste de uma beta. Por exemplo, `0.13.9.b.1` é a primeira rodada da beta `0.13.9` e usa a pasta `Beta-teste`.

A versão oficial pode promover o mesmo conjunto de funcionalidades aprovado na beta. O número com três componentes identifica essa promoção. A decisão de publicar uma versão oficial cabe ao responsável pelo projeto.

## APKs locais

Todos os APKs disponíveis quando esta organização foi criada foram classificados como testes. Os arquivos históricos de três componentes conservaram seu nome e seus bytes e foram movidos para Beta-teste. O inventário nessa pasta registra os caminhos anteriores, os destinos e seus SHA-256.

A antiga 0.13-beta foi recompilada como 0.13.1 para que o nome do arquivo, os metadados Android e os Ajustes mostrem a mesma versão. O pacote e o certificado de atualização são os mesmos. O original foi preservado em Beta-teste/Histórico/NoteMe-0.13.1.apk. Esse original conserva a versão interna 0.13-beta e serve como referência histórica. A build para instalar está diretamente em Beta-teste/NoteMe-0.13.1.apk.

As cópias idênticas encontradas durante a organização foram consolidadas após verificar seu SHA-256. Cada caminho original consta no inventário.

## Gerar uma build

Defina `versionName` e `versionCode` em `app/build.gradle.kts`. O `versionCode` é um contador crescente em cada atualização entregue, inclusive na promoção de beta para oficial. A 0.13.9.b.3 usa o código 45 e sucede a 0.13.9.b.2 de código 44.

| Modalidade | Comando Gradle | Saída e uso |
| --- | --- | --- |
| Development | `./gradlew :app:assembleDebug` | `app/build/outputs/apk/debug/app-debug.apk`. D8, assinatura de desenvolvimento e depuração. |
| Laboratory | `./gradlew :app:assembleLab` | `app/build/outputs/apk/lab/app-lab.apk`. Pacote `com.local.notedesk.android.lab`, assinatura de teste e profiling via shell. A configuração padrão inclui as otimizações aprovadas. |
| Beta | `./gradlew :app:packageUpdate` com versão `x.y.z.b.N` | `Beta-teste/Vibrancy-<versão>.apk`. Variante `beta` com o pacote oficial e a chave local compatível. |
| Oficial | `./gradlew :app:packageUpdate` ou `./gradlew :app:bundleOfficial` com versão `x.y.z` | APK em `Oficial-release/` ou AAB em `app/build/outputs/bundle/release/`. Requer credenciais de produção. |

Para repetir os braços Lab, use `-PlabR8=false` para D8, `-PlabShrink=false -PlabBaselineProfile=false` para R8 isolado, ou `-PlabBaselineProfile=false` para R8 com redução de recursos e apenas os perfis transitivos. A instalação via ADB em aparelho de uso cotidiano fica restrita ao Lab.

O empacotamento usa Python 3.11 ou posterior e as ferramentas `aapt2`, `apksigner` e `profgen` do SDK. Configure `VIBRANCY_PYTHON` se o interpretador local tiver outro nome. Para a Beta, indique o keystore existente via `VIBRANCY_BETA_KEYSTORE` se estiver fora do local padrão de desenvolvimento. A validação exige a impressão digital compatível com a Beta anterior. O APK só entra no canal após testes unitários, lint da variante e verificação do artefato. Mapeamento, manifesto, assinatura e verificação do perfil ficam em `Artefatos-build/<versão>/<variante>/<sha256>/`. Um arquivo de canal com o mesmo nome e bytes diferentes é preservado.

Quando houver assinatura de produção, forneça localmente `VIBRANCY_OFFICIAL_KEYSTORE`, `VIBRANCY_OFFICIAL_STORE_PASSWORD`, `VIBRANCY_OFFICIAL_KEY_ALIAS` e `VIBRANCY_OFFICIAL_KEY_PASSWORD`. Sem essas credenciais, o pedido de artefato Oficial assinado falha. `./gradlew :app:assembleRelease :app:bundleRelease` pode gerar saídas para inspeção sem credenciais. As saídas sem assinatura são apenas para inspeção.

O Baseline Profile próprio versionado é compartilhado por Beta, Oficial e Lab otimizado. No momento, a configuração aprovada usa R8, redução de recursos e Baseline Profile. [Validação no A06 e regeneração do perfil](docs/performance-0140/08-runtime-distribuicao.md)

## GitHub

As releases beta usam o identificador Pre-release do GitHub e Preview no título, por exemplo Vibrancy 0.13.9.b.1 — Preview. A tag acompanha o número, como v0.13.9.b.1. As versões históricas 0.12.1 e 0.13.0 também são previews, preservando suas tags e seus arquivos publicados.

Novas versões oficiais usam três componentes, como Vibrancy 0.13.9 e tag v0.13.9. A promoção é feita após aprovação. Os links de download dos previews apontam para a tag correspondente ou para a lista de releases.

O identificador Android existente, o certificado e o versionCode permitem atualizar uma instalação. A classificação Preview no GitHub apresenta o canal ao público.

Evidências transitórias de testes, análises e capturas ficam em `Temporario/`, ignorada pelo Git. As builds ficam em `Beta-teste/` ou `Oficial-release/`.

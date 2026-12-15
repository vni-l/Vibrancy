# Etapa 8 · Runtime, compilação e distribuição

> Registro histórico: as variantes e comandos desta análise descrevem os experimentos de 2026-12-11. O Lab atual é depurável e os canais vigentes estão em [VERSOES.md](../../VERSOES.md).

11 de dezembro de 2026 · Branch `test`, `ad7b56825388e816e11f6abf3f86806e6928c5ba` e alterações locais da beta `0.13.9.b.2`, código 44 · [Protocolo](protocolo.md) · [Arquitetura e prova da Etapa 7](07-integracao-arquitetural.md)

## Configuração original

| Item | Resultado da auditoria |
| --- | --- |
| Ferramentas | Gradle 9.3.1, AGP 9.1.1 com Kotlin incorporado 2.2.10, plugin Compose Compiler 2.2.10, Compose BOM 2025.05.01, bytecode Java 17. Build Tools 36.0.0, SDK mínimo 26, alvo e compilação 37. A auditoria preservou as versões. |
| Variantes e distribuição | `debug` e `release` padrão, sem flavors. `packageUpdate` depende de `assembleDebug` e copia esse APK para a pasta local apontada pelo formato da versão. A configuração release de produção não declara chave, minificação ou remoção de recursos. Os ensaios usaram release sintético, `profileable`, com a chave descartável do laboratório. |
| R8 e regras | Sem regras `keep` próprias no checkout. O braço R8 usa regras de consumidor e `proguard-android-optimize.txt`, com remoção de recursos como fator separado. As regras mescladas geradas pelo AAPT preservam Activity, CoreComponentFactory, provider inicializador e receiver de perfil. O código próprio usa formatos explícitos de armazenamento e exportação. A compatibilidade em release ainda precisa cobrir AndroidX Startup, SAF, tarefas, miniaturas, vínculos e persistência. [Regras mescladas](../../Temporario/performance-0140/etapa-08/apks/r8-controle-mapping/configuration.txt) |
| AndroidX Startup | O manifesto mesclado registra `InitializationProvider`, `EmojiCompatInitializer`, `ProcessLifecycleInitializer`, `ProfileInstallerInitializer` e `ProfileInstallReceiver`. Os metadados têm função no provisionamento de emoji, lifecycle e perfil. Ausência de atribuição causal de custo impede remover inicializadores com base apenas no manifesto. |
| Perfis | `baseline.prof` e `baseline.profm` chegam por dependências transitivas. O controle D8 tem 34.964 regras decodificadas e zero símbolos próprios como donos de regras. O `ProfileInstaller` transitivo é 1.4.0. O checkout não possui `baseline-prof.txt` nem `startup-prof.txt` do aplicativo. |

`TotalTime` e o primeiro quadro da Activity podem melhorar sem reduzir o tempo até o cartão com prévia. R8 e Startup Profile alteram o artefato. O Baseline Profile informa a compilação ART. O primeiro desenho do editor continua sujeito a análise, layout e compilação de shaders. A Etapa 5 encontrou shaders ligados ao primeiro quadro da nota fixada e um shader frio sem token desse quadro. Nenhum aquecimento gráfico foi incorporado. [Auditoria de renderização](05-auditoria-arquitetural.md#renderthread-e-shaders) · [Documentação de Baseline e Startup Profiles](https://developer.android.com/topic/performance/baselineprofiles/difference-baseline-startup)

## Coleta ART experimental

No Galaxy A06, release profileable e não minificado, foi usado `ProfileInstallReceiver` da dependência existente, `verify` e limpeza dos perfis somente do pacote sintético. O comando `SAVE_PROFILE` retornou 12. `pm dump-profiles --dump-classes-and-methods` produziu um dump de inicialização/Home com 17.025 linhas e 799 linhas com dono no namespace do Vibrancy antes de excluir sondas. A captura veio de duas inicializações frias com biblioteca sintética de 25 notas. O `TotalTime` de 747 ms da última captura pertence à extração, fora da comparação representativa. Uma tentativa da série de Recentes/editor parou sem localizar o retorno na tela. Nenhum pacote adicional de instrumentação foi instalado. [Dump de Home](../../Temporario/performance-0140/etapa-08/coleta-desbloqueada/startup-bruto.txt) · [Resultado do receiver](../../Temporario/performance-0140/etapa-08/coleta-desbloqueada/startup-bruto-save.txt) · [Coleta manual no Android](https://developer.android.com/topic/performance/baselineprofiles/manually-create-measure)

O seletor preserva regras exatas observadas, sem wildcards. Filtra donos sintéticos e separa o subconjunto startup, restrito a tipos da travessia inicial. O perfil da Home ficou com 761 regras Baseline e 536 de startup. No braço R8, `profgen dumpProfile` usa o mapa do artefato correspondente. Presença de regras no APK, sucesso do receiver e `pm art dump` verificam etapas diferentes da aplicação efetiva. No A06, o braço D8 Baseline de Home retornou `INSTALL_PROFILE result=1` e passou a `speed-profile` após o comando explícito. Com instalação comum, o mesmo APK iniciou em `verify`, motivo `install`. [Filtro](../../Temporario/performance-0140/etapa-08/selecionar-perfis.py) · [Receiver](../../Temporario/performance-0140/etapa-08/piloto-d8-baseline-profile/profileinstaller.txt) · [Estado ART parcial](../../Temporario/performance-0140/etapa-08/piloto-d8-baseline-profile/art-antes.txt)

## Braços de comparação e aceite

| Braço | Fator isolado | Verificação |
| --- | --- | --- |
| D8 controle e D8 com Baseline próprio | Regras próprias com arquitetura e layout constantes | Comparar instalação normal dos dois APKs e confirmar o efeito adicional de ART `speed-profile` com o mesmo artefato. |
| R8 controle e R8 com shrink | Otimização e remoção de código, seguidas pela remoção de recursos em um braço próprio | Medir APK e classes/recursos removidos. Validar fluxos em release, incluindo componentes referenciados pelo manifesto e consumidores de recursos. |
| R8 controle, R8 Baseline e R8 Baseline + Startup | Perfil ART e, separadamente, organização do DEX no build | Verificar `r8.json` no AAB e medir os pares sob o mesmo modo ART. Comparar cobertura do perfil reescrito. |
| `verify`, `speed-profile` e `speed` | Estado ART controlado do mesmo APK | Só `speed` como teto diagnóstico. Registrar instante inicial e final com `pm art dump`, distinguindo instalação comum e preparação deliberada. |

### Efeito no artefato sintético

| APK | Bytes totais | DEX, quantidade e bytes expandidos | Recursos no ZIP, bytes | Perfil `.prof` + `.profm`, bytes | Regras próprias decodificadas |
| --- | ---: | ---: | ---: | ---: | ---: |
| D8 controle | 7.323.814 | 2 · 19.808.384 | 473.517 | 9.451 + 385 | 0 |
| D8 Baseline de Home | 7.323.814 | 2 · 19.808.384 | 473.517 | 10.027 + 503 | 761 |
| R8 controle | 1.835.027 | 1 · 2.362.652 | 473.517 | 6.411 + 775 | 3 |
| R8 com remoção de recursos | 1.462.170 | 1 · 2.362.708 | 113.992 | 5.169 + 775 | 3 |
| R8 Baseline de Home | 1.835.027 | 1 · 2.362.652 | 473.517 | 6.450 + 783 | 184 |
| R8 Baseline e Startup de Home | 1.851.469 | 2 · 2.407.908 | 473.517 | 6.771 + 804 | 247 |

O Baseline de Home adicionou **694 bytes** às duas entradas de perfil do D8, com tamanho total do APK igual após empacotamento e alinhamento. As três regras próprias após R8 no braço sem perfil próprio são resultado da reescrita do perfil combinado usado por esse build. O APK R8 ficou cerca de **75% menor** que o controle D8 no mesmo código sintético. A remoção de recursos reduziu mais cerca de **20%** sobre o braço R8. O artefato demonstra o efeito no tamanho. A compatibilidade dos recursos e a estabilidade em jornadas completas exigem verificação física antes do aceite. [Hash D8](../../Temporario/performance-0140/etapa-08/apks/d8-controle.sha256) · [Hash D8 Baseline](../../Temporario/performance-0140/etapa-08/apks/d8-baseline.sha256) · [Hash R8](../../Temporario/performance-0140/etapa-08/apks/r8-controle.sha256) · [Hash R8 com remoção](../../Temporario/performance-0140/etapa-08/apks/r8-recursos.sha256)

Os DEX dos dois D8 são idênticos por hash. R8 controle e R8 Baseline também têm o mesmo DEX. Ao fornecer o Startup Profile em `src/main/baselineProfiles/startup-prof.txt`, o R8 9.1.31 separou um `classes.dex` de 120.756 bytes com a marca `startup: true` e um segundo DEX de 2.287.152 bytes. O APK passou a ocupar mais 16.442 bytes frente ao R8 Baseline. O teste inicial com `startup-prof.txt` na raiz de `src/main` conservou o layout anterior e `startup: false`. Esse artefato ficou fora da comparação. [Metadados R8](../../Temporario/performance-0140/etapa-08/apks/r8-startup-r8.json) · [Hash do APK Startup](../../Temporario/performance-0140/etapa-08/apks/r8-startup.sha256)

O controle sintético executou **92 testes sem falhas**, incluindo três do laboratório da Etapa 6. O lint `debug` e `release` registrou zero erros e dois avisos das sondas e do manifesto de auditoria. A referência de produção da Etapa 7 registrou 89 testes e lint sem ocorrências. A Etapa 4 já mostrou ganho no recorte de rolagem com ART `speed` e PSS maior. Isso motiva a série parcial. Nenhum perfil ou parâmetro de build foi integrado em produção. [Gradle do controle](../../Temporario/performance-0140/etapa-08/apks/d8-controle-gradle.log) · [Performance em instalação normal](04-benchmark-competitivo.md#medições-e-cobertura)

### Triagem física de primeira abertura

Uma passagem por condição, instalação nova do pacote sintético e 25 notas sem índice persistido antes da Home. A rolagem rápida veio após a primeira janela. Estado térmico 0 nas janelas aceitas. `TotalTime` é o tempo do Activity Manager. O cartão usa a correlação de desenho com o primeiro quadro apresentado. P95 e deadlines usam FrameTimeline. Resultados em ordem fixa para triagem de viabilidade.

| APK e ART | TotalTime | Cartão desde `onCreate` | P95/deadlines perdidos, gesto rápido | PSS Home → após gesto |
| --- | ---: | ---: | ---: | ---: |
| D8 controle, instalação normal | 1.440 ms | 1.697,74 ms | 41,42 ms / 31,25% | 77,1 → 89,7 MiB |
| D8 Baseline de Home, instalação normal | 867 ms | 1.108,29 ms | 51,78 ms / 54,76% | 68,3 → 79,9 MiB |
| D8 Baseline de Home, `speed-profile` | 590 ms | 584,08 ms | 19,75 ms / 5,56% | 83,6 → 93,3 MiB |
| D8 controle, `verify` forçado | 735 ms | 977,52 ms | 47,19 ms / 51,11% | 69,6 → 89,7 MiB |
| D8 controle, `speed` | 952 ms | 1.046,67 ms | 34,62 ms / 20,75% | 94,3 → 105,2 MiB |
| R8 controle, instalação normal | 536 ms | 654,27 ms | 24,28 ms / 11,11% | 56,6 → 68,2 MiB |
| R8 Baseline de Home, instalação normal | 727 ms | 771,31 ms | Sem gesto nesta passagem | 57,6 MiB na Home |
| R8 Baseline e Startup de Home, instalação normal | 693 ms | 778,09 ms | Sem gesto nesta passagem | 59,8 MiB na Home |

O perfil aplicado explicitamente registrou o menor P95 neste recorte e continuou acima de 16,7 ms. Os dois APKs R8 do par Startup iniciaram em `verify`. A reorganização de DEX coincidiu com uma diferença de −34 ms em `TotalTime` e +6,78 ms no cartão útil, em uma passagem por braço após resfriamento. A dispersão entre instalações, uma só execução por célula e a ausência de contrabalanço impedem atribuição causal. A janela do R8 com redução de recursos encerrou em estado térmico 1 e foi excluída. A captura do perfil de editor encontrou transições sem foco ou sem a nota esperada. Editor, digitação, paridade dos recursos e entrega do perfil pela loja seguem pendentes. [Amostras correlacionadas](../../Temporario/performance-0140/etapa-08/piloto-amostras.json) · [Janela excluída](../../Temporario/performance-0140/etapa-08/piloto-r8-recursos-normal.log)

## Reprodução

Os scripts e artefatos estão em `Temporario/performance-0140/etapa-08/`. Os APKs desta série contêm os modos do laboratório da Etapa 6. Todas as medições usam o mesmo caminho `controle`. Os números de tamanho descrevem esses APKs sintéticos, incluindo suas sondas. `compilar.sh` prepara os braços em cópia e preserva perfis binários decodificados e mapas. `runtime.py` guarda o estado ART, correlação de apresentação, PSS e métricas de quadros. Os caminhos de saída devem ser inéditos. Elimine apenas o APK, XML e dump sintéticos da própria sessão e confirme o pacote real. [Compilação](../../Temporario/performance-0140/etapa-08/compilar.sh) · [Coleta](../../Temporario/performance-0140/etapa-08/runtime.py) · [Validação dos artefatos e DEX](https://developer.android.com/topic/performance/baselineprofiles/debug-baseline-profiles)

```bash
stage="$PWD/Temporario/performance-0140/etapa-08"
VIBRANCY_RUNTIME_PROFILES="$stage/perfis-home" bash "$stage/compilar.sh" r8-startup
python "$stage/runtime.py" "$stage/apks/d8-baseline.apk" "$stage/serie-parcial-AAAAMMDD" \
  --art profile --rounds 3 --home-only --scroll
python "$stage/../resumir.py" "$stage/serie-parcial-AAAAMMDD.json" "$stage/serie-parcial-AAAAMMDD"
```

Para refazer um APK já produzido, preserve o conjunto anterior em outro caminho antes da execução. O braço `profile` instala a versão do perfil incluída no próprio APK pelo `ProfileInstaller` e solicita compilação parcial. Ele representa um teste controlado do perfil, sem equivaler à entrega de metadados por uma loja.

## Etapa 1 da integração · Release experimental com D8

Em 11 de dezembro de 2026, a variante `lab` foi gerada em cópia isolada da beta local 0.13.9.b.2, código 44. Ela herda `release`, usa o pacote `com.local.notedesk.android.lab` e a configuração de assinatura `debug`. O manifesto exclusivo de `lab` habilita `profileable` via shell. A variante Debug e a tarefa `packageUpdate` continuam com o fluxo anterior.

```sh
ANDROID_USER_HOME="$XDG_CONFIG_HOME/.android" ./gradlew --offline --no-daemon :app:assembleLab
```

Execute o comando na cópia isolada com o JDK, SDK, cache do Gradle e a chave de desenvolvimento já disponíveis no Dev-main. A saída relativa é `app/build/outputs/apk/lab/app-lab.apk`.

| Verificação | Resultado |
| --- | --- |
| Build | `assembleLab` e `lintVitalLab` concluídos. O Gradle precisou de acesso ao socket local para coordenar travas. O log registra avisos sobre a versão do XML do SDK e a biblioteca nativa empacotada sem remoção dos símbolos. |
| Manifesto | Pacote `com.local.notedesk.android.lab`, versão 0.13.9.b.2, código 44, SDK mínimo 26 e alvo 37. `debuggable` ausente e `profileable android:shell="true"`. A autoridade AndroidX Startup usa o pacote do laboratório. |
| Assinatura | `apksigner verify --verbose --print-certs` aprovou a assinatura v2, com um assinante `C=US, O=Android, CN=Android Debug`. SHA-256 do certificado `e77fe22d2c0b56f9ccf63eb42a8f6a2ddb07f381d987a5f96b859bbccd49d0b6`. |
| DEX e recursos | D8 9.1.31 em modo `release`. R8 e redução de recursos desativados. APK com 7.296.659 bytes. DEX expandidos com 14.066.576 e 5.691.160 bytes, total de 19.757.736 bytes. |
| Perfis | `baseline.prof` com 9.417 bytes e `baseline.profm` com 385 bytes. O perfil textual mesclado tem 1.817 regras, sem donos no namespace do app. ProfileInstaller 1.4.0. A variante mantém os perfis transitivos e não inclui Baseline Profile próprio nem Startup Profile. |
| Armazenamento | Notas, rascunho, anexos e área temporária de exportação usam `filesDir`. Preferências usam `getSharedPreferences` e o índice usa `cacheDir`. O identificador separado isola essas áreas. Importação, exportação e fotos usam seletores de documento ou conteúdo. Essas interações com áreas compartilhadas ficaram fora do teste mínimo. |

SHA-256 do APK `85b0100dac42a482ba1b34f7364d3cfb5c398c32ff94930144aaac7a7ac07c43`. [APK experimental](../../Temporario/release-experimental-0.13.9.b.2.T7SQrk/app/build/outputs/apk/lab/app-lab.apk) · [Manifesto empacotado](../../Temporario/release-experimental-0.13.9.b.2.T7SQrk/manifesto-apk.txt) · [Assinatura](../../Temporario/release-experimental-0.13.9.b.2.T7SQrk/assinatura.txt) · [Log do Gradle](../../Temporario/release-experimental-0.13.9.b.2.T7SQrk/gradle-lab.log)

**Teste funcional aprovado no Galaxy A06 (SM-A065M, Android 16, API 36, arm64-v8a).** A instalação via ADB e a abertura a frio foram concluídas. A nota sintética foi criada, lida e editada pela interface do laboratório. O texto revisado apareceu na lista e foi conferido no editor após encerrar e reiniciar o processo do laboratório.

O Android atribuiu ao laboratório o UID 10819 e o diretório `/data/user/0/com.local.notedesk.android.lab`. O app cotidiano permaneceu com UID 10716, diretório próprio e os mesmos metadados de caminho, versão e data da última atualização. Somente o pacote sintético instalado nesta sessão foi removido ao final.

O teste cobriu um aparelho e uma nota. Não houve benchmark, exercício dos seletores compartilhados, compilação forçada de perfil pelo ART nem validação da entrega pela Play. A instalação foi feita só com o APK, sem os arquivos `.dm` adicionais gerados pelo AGP. [Registro do teste funcional](../../Temporario/release-experimental-0.13.9.b.2.T7SQrk/teste-funcional.txt)

## Consolidação da 0.13.9.b.3 · referência

O APK D8 aprovado foi copiado para `Artefatos-build/0.13.9.b.2/lab-d8/`, junto com SHA-256, manifesto, assinatura, log e inventário das fontes. A cópia confere com o SHA-256 da Etapa 1 e com o APK Lab encontrado no A06. Os hashes das fontes funcionais coincidem com o checkout atual. O build script mudou para iniciar o ensaio R8. A Beta 0.13.9.b.2 e o Lab de referência têm assinatura v2 válida e o mesmo SHA-256 de certificado.

### Fase A · R8 no Galaxy A06

`assembleLab` e `lintVitalLab` concluídos. R8 9.1.31 no DEX e no mapa, com `proguard-android-optimize.txt`, regras de consumidor e regras geradas pelo manifesto. A configuração mesclada conserva a Activity e os componentes AndroidX por regras específicas. O APK tem **1.791.328 bytes (−75,45%)**, um DEX de 2.306.996 bytes e 493.796 bytes de recursos expandidos, iguais ao Lab D8. Os perfis transitivos foram reescritos e decodificam em 8.523 regras. Identidade `.lab`, ausência de depuração, profiling via shell e assinatura v2 conferidos. SHA-256 `3f5160ac24db3728fab75250b7fe276def0875467a848b355b7c04909495ad20`. APK, mapa, configuração e perfis em `Artefatos-build/0.13.9.b.2/lab-r8/`.

No A06, uma nota criada no Lab foi lida, editada, salva automaticamente e reaberta após reiniciar o processo. Recentes, Biblioteca e Ajustes abriram. A importação e a exportação individual pelo seletor Android produziram um Markdown de 10.752 bytes idêntico à entrada. **R8 aprovado para o ensaio de remoção de recursos.** O teste não instalou a variante de pacote oficial.

### Fase B · remoção de recursos

`assembleLab -PlabShrink=true` concluiu com `minifyLabWithR8` e `convertShrunkResourcesToBinaryLab`. O APK passou a **1.424.483 bytes (−20,48% sobre o Lab R8)**. Os recursos expandidos passaram de 493.796 para 123.949 bytes. O DEX ficou em 2.307.080 bytes. Assinatura v2, manifesto e os dois perfis foram conferidos, com 8.526 regras decodificadas. SHA-256 `10ddada0aaa37cd2d1376deeca896ad9d2a09145b255f2ec0839d7f17554a57d`. APK, mapa, `resources.txt` e configuração em `Artefatos-build/0.13.9.b.2/lab-recursos/`.

No A06 foram verificados o editor com o Markdown longo, navegação, tema claro e escuro, paleta Sálvia e menu de formatação/anexo com seus ícones renderizados. A tabela do APK preserva também o tema Android, recursos de launcher e o XML apontado pelo manifesto. As fontes do app são do sistema e a paleta é definida pelo próprio aplicativo. **Redução de recursos aprovada no teste reduzido.**

### Fase C · coleta das quatro jornadas

O coletor da Etapa 8 foi reaproveitado no Galaxy A06 com o Lab D8 preservado, modo ART `verify` e a instalação automática de perfil temporariamente suprimida no Lab durante a captura. Foram exercitados dois inícios frios, prévias e rolagem de Recentes, Biblioteca, abertura e rolagem de uma nota longa, inserção e remoção de texto, criação, salvamento e reabertura. O receiver retornou 12 e `pm dump-profiles` gerou o dump. O filtro selecionou **1.106 regras próprias observadas**, incluindo `NotesViewModel.open`, `edit`, `newPage`, `savePending` e `NoteStore.save`. As regras ficam em `app/src/productionProfiles/baseline-prof.txt`. O APK otimizado com esse perfil segue para verificação de empacotamento e aplicação.

O Lab final manteve 1.424.483 bytes e empacotou `baseline.prof` (6.412 bytes) e `baseline.profm` (766 bytes). O `profgen` com o mapa do R8 encontrou 9.059 regras decodificadas, 275 com dono no Vibrancy e 122 métodos exatos da coleta original. O braço R8 com recursos, sem o perfil próprio, tinha cinco regras de classes do app e nenhum desses métodos. SHA-256 `f0b02298a203b8d47704366ae5f776c1b4e313b8cf7f749c05db0ab1b4a30062`. As evidências estão em `Artefatos-build/0.13.9.b.2/lab-perfil/`.

Em instalação normal no A06, o ART registrou `verify`, motivo `install`. A execução explícita de `INSTALL_PROFILE` via ProfileInstaller 1.4.0 retornou 1. O comando de compilação retornou `Success` e `pm art dump` registrou `speed-profile` e a imagem `base.art` para `arm64`. **Baseline Profile aprovado no Lab.** A compilação orientada por perfil via loja continua fora desta validação.

### Fase D · Startup Profile adiado

O ensaio anterior comprovou a reorganização do DEX, com aumento de 16.442 bytes no braço histórico. A passagem única apresentou −34 ms em `TotalTime` e +6,78 ms até o cartão com prévia. Essa evidência não sustenta integrar Startup Profile nesta Beta. O Baseline cobre as quatro jornadas e entra sozinho.

### Regeneração explícita do Baseline Profile

Use um aparelho de laboratório com dados sintéticos. Execute no projeto com o SDK e a chave de teste já configurados. O comando Gradle de coleta usa D8 no pacote `.lab`; o build cotidiano consome o TXT versionado.

```sh
./gradlew :app:assembleLab -PlabR8=false
adb -s "$serial" install -r app/build/outputs/apk/lab/app-lab.apk

pkg=com.local.notedesk.android.lab
receiver="$pkg/androidx.profileinstaller.ProfileInstallReceiver"
adb -s "$serial" shell am broadcast -a androidx.profileinstaller.action.SKIP_FILE \
  -n "$receiver" --es EXTRA_SKIP_FILE_OPERATION WRITE_SKIP_FILE
adb -s "$serial" shell am force-stop "$pkg"
adb -s "$serial" shell cmd package compile -f -m verify "$pkg"
adb -s "$serial" shell pm art clear-app-profiles "$pkg"
```

Faça as quatro jornadas no Lab. Abra a Home a frio e aguarde a prévia. Role Recentes, visite Biblioteca e abra uma nota. No editor, role, insira e remova texto e espere o salvamento. Crie uma nota sintética, salve e reabra. Em seguida, com o Lab em execução, solicite o dump.

```sh
adb -s "$serial" shell am broadcast -a androidx.profileinstaller.action.SAVE_PROFILE -n "$receiver"
adb -s "$serial" shell pm dump-profiles --dump-classes-and-methods "$pkg"
mkdir -p Artefatos-build/perfil-candidato
adb -s "$serial" pull "/data/misc/profman/$pkg-primary.prof.txt" Artefatos-build/perfil-candidato/jornadas.txt
python3 scripts/selecionar-baseline-profile.py Artefatos-build/perfil-candidato/jornadas.txt \
  Artefatos-build/perfil-candidato/baseline-prof.txt
adb -s "$serial" shell am broadcast -a androidx.profileinstaller.action.SKIP_FILE \
  -n "$receiver" --es EXTRA_SKIP_FILE_OPERATION DELETE_SKIP_FILE
```

Confira as regras de abertura, navegação, edição, criação e salvamento. Após aprovar a alteração, atualize `app/src/productionProfiles/baseline-prof.txt` e gere o Lab otimizado. Revalide os métodos com `profgen dumpProfile` e o mapa correspondente. Use o broadcast `INSTALL_PROFILE`, depois `cmd package compile -f -m speed-profile` e `pm art dump`, sempre no pacote Lab. [Procedimento manual do Android](https://developer.android.com/topic/performance/baselineprofiles/manually-create-measure)

### Fase E · série reduzida no Galaxy A06

Cinco processos frios por célula. Os números são `TotalTime` do Activity Manager, em ms, com mediana e intervalo observado. Os três APKs usaram o mesmo identificador e certificado Lab, a mesma revisão funcional e a mesma biblioteca Lab preservada entre instalações. A bateria estava a 34 °C no início de cada braço, com USB conectado, tela de 720 × 1.600 e estado térmico 0. Os processos foram encerrados a cada repetição. Os caches persistentes da biblioteca e do sistema foram mantidos. Os estados ART foram medidos antes e depois de cada célula.

| Lab | Instalação normal, `install-spqr` | ART `verify` forçado | ART `speed-profile` explícito |
| --- | ---: | ---: | ---: |
| D8, perfis transitivos | 601 [494–1.075] | 551 [508–582] | — |
| R8 e recursos, perfis transitivos | 386 [374–599] | 425 [414–620] | — |
| R8, recursos e Baseline próprio | 394 [383–1.088] | 412 [397–469] | 319 [304–332] |

A mediana de início da Activity do Lab final foi menor que a do D8 nas duas comparações pareadas por tipo de instalação ou modo ART. A instalação normal teve maior dispersão. A diferença entre os dois APKs R8 ficou inconclusiva. O resultado com compilação explícita descreve o próprio APK no modo controlado. A ordem foi fixa e a medição não separa o efeito individual das técnicas. A avaliação de fluidez do Lab D8 pelo proprietário permanece qualitativa.

A coleta de rolagem da Home teve um quadro útil por célula, insuficiente para percentis ou prazo de renderização. As massas exatas de 25 e 200 notas e as latências até Home utilizável, primeira prévia, abertura e edição ficaram sem medição controlada. A biblioteca já existente no pacote Lab foi preservada. A nota de 10.152 caracteres foi coberta pelas jornadas funcionais. A instrumentação anterior dependia de um APK sintético com outro pacote. O Macrobenchmark AndroidX estava indisponível no checkout, então a série usou ADB e Activity Manager. Os dados brutos ficam em `Artefatos-build/0.13.9.b.2/medicao-a06/`.

O único lote complementar rolou a nota longa no editor, com cinco pares de gestos por APK e ART `verify`. Coleta por `gfxinfo framestats`, de `IntendedVsync` a `FrameCompleted`, com estado térmico 0.

| Lab | Quadros | P50 | P95 | Quadros além de `FrameDeadline` |
| --- | ---: | ---: | ---: | ---: |
| D8, perfis transitivos | 120 | 10,35 ms | 13,03 ms | 0/120 |
| R8, recursos e Baseline próprio | 119 | 9,19 ms | 11,26 ms | 0/119 |

O recorte de rolagem do editor não apresentou regressão. A conclusão se aplica à nota longa e aos gestos registrados. A série reduzida sustentou a geração da candidata, com a confirmação em uso cotidiano reservada ao proprietário.

### Fase F · quatro modalidades de build

O canal é selecionado pelo formato de versão e usa `assembleBeta` ou `assembleRelease`. Development continua em `debug`, e Laboratory mantém o pacote `.lab`, a assinatura de teste e o manifesto exclusivo. Beta e Oficial compartilham R8, remoção de recursos e perfil próprio versionado. O verificador confere a variante, os metadados do APK, a ausência de depuração e profiling de laboratório, a assinatura, o R8 e os perfis, inclusive métodos do perfil próprio. O mapa e a configuração são arquivados por versão, variante e SHA-256 antes de a cópia entrar no canal.

Foram simuladas duas trocas de artefato. O verificador recusou o Debug histórico com o identificador oficial por estar depurável e recusou o Lab pelo identificador de pacote. Nenhuma das duas simulações criou um destino de distribuição. A configuração Oficial só aceita uma assinatura de produção fornecida explicitamente. As credenciais definitivas permanecem pendentes.

O AGP mantém as tarefas de testes unitários no build type Debug deste projeto. O empacotamento reaproveita `testDebugUnitTest` e roda o lint da variante de entrega. O ensaio inicial de `testBetaUnitTest` confirmou que a tarefa não existe nesta configuração.

### Fase G · assinatura e código de versão

A Beta 0.13.9.b.2 tem o pacote `com.local.notedesk.android`, código 44 e assinatura v2 válida. O SHA-256 do certificado é `e77fe22d2c0b56f9ccf63eb42a8f6a2ddb07f381d987a5f96b859bbccd49d0b6`. A inspeção dos APKs dos canais e do histórico Git local confirmou 44 como o maior código encontrado e deixou 45 disponível. A configuração da candidata registra 0.13.9.b.3/código 45, com a chave local existente. A entrega exige a confirmação criptográfica do mesmo SHA-256 de certificado. A atividade via ADB ficou restrita a `.lab`. No A06, o pacote cotidiano continuava com código 44 e a mesma data de atualização após a série principal.

### Fase H · candidata Beta entregue localmente

`packageUpdate` concluiu com os lints Debug e Beta sem ocorrências e com `assembleBeta` usando R8, remoção de recursos e o perfil versionado. A candidata está em `Beta-teste/Vibrancy-0.13.9.b.3.apk`, com **1.424.447 bytes**, ou **85,75% menor** que a Beta Debug 0.13.9.b.2. O APK tem o pacote `com.local.notedesk.android`, versão **0.13.9.b.3**, código **45** e assinatura v2 cujo SHA-256 de certificado coincide com o da rodada anterior. O manifesto ficou livre de flags de depuração e profiling do Lab. Completaram a verificação a integridade ZIP, o marcador do R8, o relatório de remoção de recursos, os dois perfis binários e métodos próprios decodificados com o mapa. A cópia no canal é idêntica ao APK gerado pelo Gradle.

- SHA-256 do APK `0194d0bc03195a2b34f6f1c1f64342ac07e2aeba6a434c6932f7428741ce990b`.
- Mapa e verificações em `Artefatos-build/0.13.9.b.3/beta/0194d0bc03195a2b34f6f1c1f64342ac07e2aeba6a434c6932f7428741ce990b/`.
- Para atualizar manualmente a Beta anterior, exporte notas e anexos por **Ajustes → Exportar todas**. Abra o APK de `Beta-teste` no Android e use **Atualizar**. Se o sistema exigir desinstalação, cancele. A atualização depende do certificado idêntico, do pacote original e de código instalado inferior a 45.

**Aprovado com ressalvas para avaliação manual da Beta.** As jornadas sintéticas executaram no Lab. A atualização sobre dados reais e os cenários de Home e biblioteca com massas controladas continuam como validações pendentes. A promoção estável depende de decisão posterior.

A suíte existente foi reexecutada com `testDebugUnitTest --rerun`. Foram **89 testes, zero falhas**. O verificador reaprovou a cópia da Beta com o mesmo SHA-256. `assembleDebug` produziu D8 depurável. Em `assembleLab -PlabR8=false`, conferiram D8, o identificador `.lab`, o manifesto `profileable`, a assinatura de teste e a ausência de depuração. O pedido de AAB Oficial assinado sem credenciais falhou com a mensagem prevista.

`assembleRelease` e `bundleRelease` geraram artefatos de inspeção otimizados. O APK tem 1.416.255 bytes e o AAB tem 3.523.260 bytes. Ambos contêm o mesmo DEX compilado por R8 e os perfis. O APK preserva o pacote oficial e o manifesto de produção. `apksigner` e `jarsigner` confirmaram que as saídas estão sem assinatura. O canal Oficial permaneceu reservado à futura entrega assinada. As saídas e o mapa estão em `Artefatos-build/0.13.9.b.3/release-inspecao/05fcb6305089a9ecc13a57b5ae936228663e3b9edffbfd243d08f4cf9a5315f7/`.

### Comparativo de APKs

| Artefato | Bytes | MB decimais | Redução sobre a Beta Debug | Compilação |
| --- | ---: | ---: | ---: | --- |
| Beta 0.13.9.b.2 | 9.993.257 | 9,993 | — | D8 Debug assinado |
| Lab D8 de referência | 7.296.659 | 7,297 | 26,98% | D8 Release, perfis transitivos |
| Lab R8 | 1.791.328 | 1,791 | 82,07% | R8, perfis transitivos |
| Lab R8 com redução de recursos | 1.424.483 | 1,424 | 85,75% | R8, recursos, perfis transitivos |
| Lab final | 1.424.483 | 1,424 | 85,75% | R8, recursos, perfis transitivos e próprio |
| Release de inspeção APK | 1.416.255 | 1,416 | 85,83% | R8, recursos e perfis, sem assinatura |
| Beta 0.13.9.b.3 | 1.424.447 | 1,424 | 85,75% | R8, recursos e perfis, assinatura v2 |

O manifesto, as fontes funcionais e os recursos de origem continuam com os mesmos hashes do Lab de referência. As alterações da sessão ficaram restritas à configuração de build, seleção e validação de artefatos, perfil e documentação. Os registros do Obsidian foram atualizados em `03-Projetos/Vibrancy/README.md` e `Decisoes.md`, usando as entradas já disponíveis no índice.

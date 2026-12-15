# Etapa 2 · Carregamento da Home e catálogo

10 de dezembro de 2026 · Vibrancy 0.13.9.b.2, código 44 · Galaxy A06 SM-A065M, Android 16

## Referência e medição

A referência é o checkout local sobre `ad7b56825388e816e11f6abf3f86806e6928c5ba`, com as alterações preexistentes de interface e recursos incluídas. A Etapa 1 manteve a janela de prefetch de cinco itens e a LRU de 48 chaves. Os números do ensaio debug anterior servem para formular hipóteses. Para comparar variantes desta etapa, o APK foi compilado em release, com acesso de profiling para o shell e ART em `speed`, sob o pacote sintético `com.vibrancy.perf.audit`. [Estado inicial e manifesto dos arquivos](../Temporario/perf-etapa-02/brutos/) · [Referência da Etapa 1](desempenho-etapa-01-recentes.md) · [Ensaio histórico em debug](desempenho-fisico-0.13.9.b.2.md)

Cada abertura fria encerra o processo e esvazia a LRU em memória. A rodada de índice vazio começa com os Markdown sem o SQLite. A seguinte usa os mesmos Markdown e o banco reconstruído na abertura anterior. Os caches de páginas do sistema são deixados sob controle do Android. A retomada quente documenta a preservação do PID e do estado no retorno à mesma atividade. O `TotalTime` de `am start -W` mede o lançamento pelo Android e usa um relógio de referência diferente das sondas desde `onCreate`.

A instrumentação separa o primeiro desenho da Home, a primeira publicação com algum cabeçalho válido, a disponibilidade da prévia de texto para o cartão, o desenho desse texto e o fim da reconciliação. Com índice vazio e fixada válida, a primeira publicação pode conter somente essa nota. As sondas de desenho são vinculadas ao `doFrame` que contém o trecho desenhado e, pelo token de display, à apresentação no SurfaceFlinger. O callback de commit confirma envio à cadeia de renderização e é mantido como medida auxiliar. As sondas detalhadas medem o SQLite e o catálogo em um APK de diagnóstico. [Coleta](../Temporario/perf-etapa-02/medir-home.py) · [Correlação FrameTimeline](../Temporario/perf-etapa-02/resumir-home.py)

## Caminho crítico verificado no código

| Fase | Trabalho e proteção |
| --- | --- |
| Inicialização | A composição acessa o `NotesViewModel` pela primeira vez. O modelo inicializa preferências, dispara `reload(restore = true)` e solicita a foto do espaço em IO. |
| Página inicial | `reload` despacha `NoteIndex.firstPage` para IO. O SQLite abre sob demanda, retorna até 15 linhas pela ordem `updated DESC, high, low` e consulta a fixada pela chave primária quando necessário. O primeiro movimento do cursor materializa a janela. `matchesSource` compara tamanho e tempos do Markdown e do sidecar com o índice. A validação inicial usa metadados. O SHA da revisão vem da leitura de conteúdo quando é necessário reconstruir uma linha. |
| Fixada e publicação | Se o índice não apresenta uma fixada válida, o modelo lê e valida essa nota diretamente. O cursor de paginação usa a última linha bruta do lote regular. A lista validada chega ao estado em Main. Organização e restauração de rascunho antecedem a liberação do indicador de inicialização. |
| Cartão | Recentes monta o prefixo visível da lista e destaca a fixada. O cache pede o payload por UUID e revisão em IO e monta o texto em `Default`. Quando o payload falta, recupera o Markdown e valida a revisão. O texto chega ao cartão, passa por composição, medição e desenho e é enviado ao SurfaceFlinger. |
| Reconciliação | Após carregar a organização, lê os cabeçalhos de todo o índice, enumera a pasta e compara os metadados por UUID. Arquivos alterados são ordenados com a fixada à frente e preparados em lotes de 15 e depois até 96. Cada leitura revalida metadados e calcula a revisão do Markdown. Escritas locais registradas em `edits` têm prioridade no snapshot e nas gravações. Ausências só geram remoção do índice depois de uma segunda verificação. |
| Paginação | A expansão visual acrescenta 15 posições. Enquanto `warmCursor` existe, Recentes também pode pedir `pageAfter`. A página vinda do SQLite passa pela validação de metadados. A publicação descarta um cursor superado pela reconciliação, filtra IDs editados e une as linhas ao estado sem duplicar UUIDs. |

O trajeto inicial com índice aproveitável valida um lote de tamanho limitado. A reconciliação lê e representa todo o catálogo em memória. A varredura ordena os conhecidos e as alterações, e cada publicação reordena o snapshot acumulado. Na reconstrução, o número de publicações cresce com o número de lotes, e os cabeçalhos já publicados voltam a entrar nessas ordenações. Na Home, a procura da fixada pode percorrer a lista recebida. Depois, um filtro preguiçoso materializa apenas o prefixo solicitado. As sondas distinguem esse desenho do custo global. [NotesViewModel](../app/src/main/java/com/vibrancy/android/NotesViewModel.kt#L360) · [NoteIndex](../app/src/main/java/com/vibrancy/android/NoteIndex.kt#L58) · [NoteCatalog](../app/src/main/java/com/vibrancy/android/NoteCatalog.kt#L81) · [Recentes](../app/src/main/java/com/vibrancy/android/VibrancyScreen.kt#L421)

## Onde a Home espera

Na amostra de diagnóstico com 200 notas e índice persistido, o deslocamento até a thread de IO levou 5,0 ms. O trabalho da primeira página levou 21,5 ms, incluindo 10,5 ms para abrir o SQLite, 0,27 ms para criar o cursor, 0,52 ms para materializar a janela, 0,81 ms para ler os registros, 7,06 ms para comparar metadados e 0,79 ms para ordenar os cabeçalhos. Na abertura com índice vazio, o SQLite levou 40,4 ms para criar ou abrir o banco. Nesse caso, a publicação inclui a recuperação da fixada pelo Markdown.

Com índice persistido, decorreram 355,5 ms entre o fim do trabalho em IO e a publicação. Nesse intervalo, o rastreamento escalonado contabilizou cerca de 280 ms de execução em Main, 62 ms adormecida e 14 ms pronta para executar. A abertura de 25 notas também mostrou uma travessia inicial de 373 ms em Main, incluindo 131 ms de medição e trabalho de composição. Há, portanto, trabalho de UI antes de Main poder aplicar a página já consultada. A contribuição do SQLite para esse trecho é limitada. No SQLite local, `EXPLAIN QUERY PLAN` selecionou o índice `recent` para as páginas e a chave primária para a fixada. [Diagnóstico físico de 200 notas](../Temporario/perf-etapa-02/brutos/decomposicao-retomada/correlacao.jsonl) · [Estados de Main](../Temporario/perf-etapa-02/brutos/decomposicao-retomada/estado-thread-main-200.csv) · [Plano em SQLite local](../Temporario/perf-etapa-02/brutos/plano-sqlite-host.txt)

Na mesma amostra, ocorreram 11 pedidos de payload SQLite e 10 renderizações de prévia após a entrada dos cartões. Os pedidos SQLite somaram 233,6 ms em corrotinas concorrentes e as renderizações somaram 1,5 ms. Esses totais incluem operações que se sobrepõem a outras prévias e à leitura do catálogo. As sondas atuais mostram o custo agregado e a sobreposição, sem isolar quanto da espera da primeira prévia decorre de disputa pelo SQLite ou por CPU.

## Escalabilidade do catálogo

Uma rodada física exploratória por condição, com sondas detalhadas. Os tempos estão em ms. A enumeração engloba as verificações de metadados e as durações internas podem se sobrepor. Escritas e publicações são contagens observadas. Com índice vazio, o estado já tinha a fixada antes da primeira publicação da reconciliação.

| Notas | Índice | Primeira página em IO | Reconciliação | Enumeração | Leituras com revisão | Transações de lote | Publicações da reconciliação |
| ---: | --- | ---: | ---: | ---: | ---: | ---: | ---: |
| 200 | Persistido | 21,5 | 190,5 | 88,7 | 0 | 0 | 1 |
| 500 | Persistido | 34,5 | 348,7 | 209,2 | 0 | 0 | 1 |
| 1.000 | Persistido | 19,9 | 552,5 | 398,8 | 0 | 0 | 1 |
| 200 | Vazio | 44,3 | 850,8 | 194,7 | 200 | 3 | 4 |
| 500 | Vazio | 28,2 | 1.477,1 | 251,5 | 500 | 7 | 8 |
| 1.000 | Vazio | 98,2 | 2.955,0 | 446,3 | 1.000 | 12 | 13 |

O trabalho da página persistida ficou no mesmo intervalo de ordem de grandeza com 200 e 1.000 notas. A enumeração persistida fez 215, 515 e 1.015 verificações do Markdown, respectivamente. São os 15 arquivos da primeira página mais a varredura global, acompanhados de uma verificação do sidecar por arquivo. Com 1.000 notas e índice vazio, os trechos de leitura e cálculo de revisão somaram 934,3 ms, a preparação dos payloads somou 567,6 ms e as transações dos lotes somaram 159,7 ms. As ordenações repetidas dos snapshots somaram 7,2 ms. A redundância de ordenação existe, mas representa uma parte pequena do custo observado nesta série. O PSS após a abertura foi de 81,7–86,4 MiB com índice persistido e 100,4–122,9 MiB com índice vazio. Cada valor vem de uma amostra após o trabalho e não registra o pico durante a reconstrução. [Traces, sondas e memória](../Temporario/perf-etapa-02/brutos/decomposicao-retomada/)

## Perfis de inicialização

O APK contém `baseline.prof` e `baseline.profm`. O perfil mesclado tem regras das dependências e nenhuma regra de `com/vibrancy/android` para `MainActivity`, `VibrancyScreen` ou o modelo. Em ART `speed`, a sonda do catálogo de 200 notas encontrou 11,3 ms em `OpenDexFilesFromOat`, 3,0 ms na criação do namespace do classloader e 0,42 ms na inicialização da região JIT. Isso não demonstrou JIT dominante na janela observada. Um ensaio sob `speed-profile` ou instalação normal continua sendo uma medição independente. [Perfil mesclado](../Temporario/perf-etapa-02/brutos/baseline-perfil-conteudo.txt) · [Eventos ART](../Temporario/perf-etapa-02/brutos/decomposicao-retomada/art-trace-200.csv)

## Integridade local

A referência passou nos 89 testes existentes e no lint sem ocorrências. Dois testes isolados elevaram a verificação a 91 casos. A suíte existente cobre conflito por revisão, escrita atômica, criação legada, exclusão, importação de Markdown, restauração de rascunho, fixação, ordenação, falha de gravação e prevalência de uma edição ou exclusão confirmada sobre uma reconciliação em curso. Os dois casos adicionais verificaram unicidade, ordem e tamanho de lote em 10, 25, 50, 100, 200, 500 e 1.000 arquivos, e cancelamento depois do primeiro lote seguido de alteração externa, exclusão, inserção de uma nota e reconstrução. Foram comparados os hashes de revisão do Markdown entre as reaberturas. Esses testes exercitam arquivos locais e o reconciliador real com índice em memória. A medição do SQLite e da interface vem do aparelho. [Testes adicionados à cópia isolada](../Temporario/perf-etapa-02/sondas/HomeCatalogAuditTest.kt) · [Resultado JVM](../Temporario/perf-etapa-02/brutos/integridade-jvm.txt)

## Comparação da inicialização do ViewModel

A candidata antecipa o primeiro acesso a `NotesViewModel` para logo antes de `setContent`. Isso deslocou a solicitação de IO em 25 notas com índice persistido de cerca de 191 para cerca de 56 ms a partir de `onCreate`. O ganho na apresentação foi menor e variou com o tamanho da biblioteca. Em 200 notas com índice persistido, um quadro da candidata não teve vínculo único com a apresentação no SurfaceFlinger. O callback de commit, disponível nas três rodadas, também piorou nessa condição.

As medianas são de três rodadas por condição. Tempos em ms desde `onCreate`, exceto a reconciliação, contada de início a fim do catálogo. Os valores em parênteses indicam quantos quadros foram vinculados à apresentação.

| Notas | Índice | APK | Home apresentada | Página | Prévia pronta | Cartão apresentado | Reconciliação | PSS MiB |
| ---: | --- | --- | ---: | ---: | ---: | ---: | ---: | ---: |
| 25 | Persistido | Referência | 482,5 | 480,3 | 577,8 | 663,2 (3) | 99,1 | 81,7 |
| 25 | Persistido | ViewModel cedo | 481,4 | 446,1 | 552,8 | 623,8 (3) | 71,0 | 80,0 |
| 25 | Vazio | Referência | 519,4 | 596,1 | 648,5 | 718,3 (3) | 185,6 | 83,0 |
| 25 | Vazio | ViewModel cedo | 490,2 | 539,0 | 592,8 | 672,5 (3) | 175,6 | 81,3 |
| 200 | Persistido | Referência | 502,8 | 499,1 | 586,0 | 668,6 (3) | 133,0 | 81,0 |
| 200 | Persistido | ViewModel cedo | 513,4 | 487,0 | 632,1 | 818,6 (2) | 220,0 | 78,0 |
| 200 | Vazio | Referência | 496,3 | 539,8 | 598,5 | 678,4 (3) | 455,0 | 88,7 |
| 200 | Vazio | ViewModel cedo | 487,5 | 546,4 | 612,0 | 686,3 (3) | 493,2 | 85,8 |

O ViewModel cedo foi rejeitado. A queda de 5,9% no cartão apresentado com 25 notas persistidas veio acompanhada de piora com 200. Depois da reconciliação, o P95 da rolagem pelo `gfxinfo` passou de 16,18 para 19,25 ms em 25 notas e de 15,88 para 18,46 ms em 200. As três amostras por variante foram coletadas em blocos, com status térmico 0, mesma resolução, densidade, escala e taxa de atualização. A diferença de P95 passa de 10% nos dois tamanhos e é uma regressão adicional neste protocolo. Os 91 testes e o lint da variante passaram. [Comparação física](../Temporario/perf-etapa-02/brutos/comparacao/) · [Patch isolado](../Temporario/perf-etapa-02/variantes/antecipar-modelo.patch) · [Testes da candidata](../Temporario/perf-etapa-02/brutos/antecipacao-jvm.txt)

## Comparação do reaproveitamento da primeira prévia

A segunda candidata lê o payload da nota em destaque durante o mesmo despacho de IO que valida a página. Em índice vazio, reaproveita o payload produzido pela leitura da fixada. O consumo é limitado a um cabeçalho com a revisão correspondente. Quando o payload falta, a recuperação existente continua em uso. O ensaio usou o mesmo protocolo, com três rodadas por condição.

| Notas | Índice | Home apresentada | Página | Prévia pronta | Cartão apresentado | Reconciliação | PSS MiB |
| ---: | --- | ---: | ---: | ---: | ---: | ---: | ---: |
| 25 | Persistido | 493,6 | 488,9 | 548,8 | 642,7 | 92,5 | 81,7 |
| 25 | Vazio | 483,0 | 547,1 | 598,8 | 665,2 | 221,5 | 86,6 |
| 200 | Persistido | 482,9 | 480,2 | 558,5 | 615,5 | 141,4 | 82,6 |
| 200 | Vazio | 490,6 | 558,0 | 596,5 | 672,9 | 445,0 | 90,3 |

Com índice persistido, a mediana do cartão caiu de 663,2 para 642,7 ms em 25 notas e de 668,6 para 615,5 ms em 200, ganhos de 3,1% e 7,9%. As faixas ainda se sobrepõem. Em 200 notas, foram 630,8–714,8 ms na referência e 603,8–656,7 ms na candidata. Na rolagem posterior à reconciliação, o P95 subiu de 16,18 para 21,00 ms com 25 notas e de 15,88 para 17,08 ms com 200. A regressão de cerca de 30% com 25 notas invalida a candidata no protocolo de triagem, mesmo com 91 testes e lint aprovados. As duas variantes ficaram nas cópias isoladas. A confirmação de cinco rodadas e a matriz física de 10 a 200 notas foram reservadas para uma candidata que passasse na triagem. [Medições da primeira prévia](../Temporario/perf-etapa-02/brutos/comparacao-previa/) · [Patch isolado](../Temporario/perf-etapa-02/variantes/primeira-previa.patch) · [Testes da candidata](../Temporario/perf-etapa-02/brutos/primeira-previa-jvm.txt)

## Paginação e retomada no aparelho

Na abertura com índice persistido e 1.000 notas, dois gestos rápidos avançaram a lista enquanto a reconciliação ainda estava ativa. A lista cruzou cinco limiares e ampliou o limite visual três vezes. Dois pedidos entraram em `requestCachedPage()` e publicaram 15 cabeçalhos cada, em 14,2 e 33,1 ms desde o início dos pedidos. As consultas `pageAfter()` somaram 2,6 ms dentro de 23,8 ms de IO para as duas páginas. As duas publicações precederam o final da reconciliação, que confirmou 1.000 cabeçalhos. Com índice vazio, houve um pedido visual com a fixada, sem cursor SQLite disponível. A unicidade e a ordem de todos os cabeçalhos foram verificadas nos testes JVM. A coleta física contou as publicações, sem registrar todos os UUIDs por página. [Log da paginação](../Temporario/perf-etapa-02/brutos/paginacao/diagnostico-rapido-1000-01-1-persistido-log.txt)

Na série diagnóstica de 1.000 notas persistidas, 50 de 53 quadros vinculados ao FrameTimeline tiveram overrun positivo na janela da reconciliação. O P95 de overrun foi de 47,46 ms. A janela incluiu os gestos e o trabalho da abertura, com eventos de `Buffer Stuffing`. O gesto separado após a conclusão registrou P95 de duração de 17,09 ms em 55 quadros no `gfxinfo`. As duas janelas usam métricas diferentes. O comparativo das candidatas usa a mesma janela de gesto após a conclusão para todas as builds. [Quadros durante a reconciliação](../Temporario/perf-etapa-02/brutos/paginacao/correlacao.jsonl) · [Rolagem posterior](../Temporario/perf-etapa-02/brutos/paginacao/diagnostico-rapido-1000-01-1-rolagem.json)

Na retomada da tarefa com estado e cache de prévias já residentes, o PID foi preservado e o Android registrou `WaitTime` de 90 ms no diagnóstico de 1.000 notas. Em outro recorte, a atividade de semeadura aqueceu apenas o processo, com índice vazio e sem criar uma LRU de prévias. O primeiro cartão foi apresentado em 984,5 ms desde `onCreate` nessa amostra isolada. Os controles físicos confirmaram fixação, desfixação e retorno de uma nota à Home com o trecho e o PID preservados. Mutação simultânea ao `pageAfter()` e cancelamento de uma página em voo ficaram sem amostra física. Nos testes locais, o cancelamento foi exercitado no reconciliador e as mutações confirmadas passaram pelos testes de integridade existentes. [Retomada](../Temporario/perf-etapa-02/brutos/paginacao/diagnostico-rapido-1000-01-1-retomada.txt) · [Verificação da interface](../Temporario/perf-etapa-02/brutos/paginacao/diagnostico-rapido-1000-01-1-integridade-ui.txt)

## Estado final e continuidade da Etapa 3

A referência física da configuração atual fica em **663 ms com 25 notas e 669 ms com 200**, para o primeiro cartão apresentado a partir de `onCreate`, em processo frio com índice persistido e cache de prévias frio. A primeira página chegou ao estado em medianas de 480 e 499 ms, e a reconciliação levou 99 e 133 ms. O alvo experimental de redução de 20% com rolagem preservada ficou sem candidata aprovada. O caminho a separar em ensaios futuros é o início de IO, a travessia em Main e os pedidos concorrentes de payload da prévia. A medição de JIT e classes em ART normal, as mutações simultâneas à paginação e o pico de memória durante catálogos maiores permanecem como lacunas.

O checkout terminou na branch `test` sobre `ad7b568`, com as alterações locais preexistentes e somente este relatório adicionado. Os hashes do código, dos recursos e da configuração de build conferem com a referência inicial. Os patches e as sondas ficam em `Temporario/perf-etapa-02`. Os APKs sintéticos, as capturas, o perfil mesclado resumido e os resultados de teste foram preservados para reprodução local. Os caches de compilação, a chave descartável e os arquivos de semeadura no aparelho foram removidos. O Galaxy A06 confirmou a ausência de `com.vibrancy.perf.audit` e a presença de `com.local.notedesk.android` no caminho original. Houve quedas de USB e uma instalação interrompida antes das séries aceitas. A retomada verificou o hash do APK e, nas sessões concluídas, o status térmico ficou em 0. O estado documentado do projeto também foi atualizado no Obsidian. [Estado final do Git](../Temporario/perf-etapa-02/brutos/git-final.txt) · [Limpeza no Galaxy A06](../Temporario/perf-etapa-02/brutos/limpeza-final-a06.txt)

## Reprodução

Os comandos abaixo usam a cópia isolada e as ferramentas da Etapa 1. A coleta aceita exclusivamente o Galaxy A06 autorizado `R9XX901CBAM`, usa a mesma massa de notas sintéticas e encerra se já houver outra instalação do pacote de teste. Use uma etiqueta nova para cada série. O código de semeadura vive no APK de teste, exige a permissão `DUMP` e recria somente o diretório privado de notas e o índice do pacote sintético. O ensaio verifica o estado térmico antes e depois de cada janela e registra no arquivo bruto as configurações lidas do aparelho.

```bash
stage=Temporario/perf-etapa-02

bash "$stage/compilar-home.sh" referencia-compacta
bash "$stage/compilar-home.sh" diagnostico-rapido
bash "$stage/compilar-home.sh" antecipacao
bash "$stage/compilar-home.sh" primeira-previa

python3 "$stage/medir-home.py" reproducao-comparacao \
  --apks referencia-compacta antecipacao --sizes 25 200 --rounds 3 \
  --rolagem --retomada --semeadura-profileable
python3 "$stage/resumir-home.py" "$stage/brutos/reproducao-comparacao"

python3 "$stage/medir-home.py" reproducao-previa \
  --apks primeira-previa --sizes 25 200 --rounds 3 --rolagem --semeadura-profileable
python3 "$stage/resumir-home.py" "$stage/brutos/reproducao-previa"

python3 "$stage/medir-home.py" reproducao-diagnostico \
  --apks diagnostico-rapido --sizes 200 500 1000 --rounds 1 --semeadura-profileable
python3 "$stage/resumir-home.py" "$stage/brutos/reproducao-diagnostico"

python3 "$stage/medir-home.py" reproducao-paginacao \
  --apks diagnostico-rapido --sizes 1000 --rounds 1 --gesto-durante --rolagem \
  --retomada --processo-quente --semeadura-profileable
python3 "$stage/resumir-home.py" "$stage/brutos/reproducao-paginacao"

(cd "$stage/referencia" && ./gradlew --offline --no-daemon --max-workers=1 :app:testDebugUnitTest :app:lintDebug)
(cd "$stage/integridade" && ./gradlew --offline --no-daemon --max-workers=1 :app:testDebugUnitTest :app:lintDebug)
```

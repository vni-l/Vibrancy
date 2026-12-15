# Vibrancy 0.13.9.b.2 no Galaxy A06

Ensaio de 9 de dezembro de 2026 no Samsung Galaxy A06 SM-A065M, Android 16 (API 36), 720 × 1600, densidade efetiva 320 dpi. A escala de animação do sistema permaneceu em 1,0.

**A rolagem foi o principal gargalo observado.** A partir do topo, o P95 ficou entre 167,8 e 181,4 ms nas bibliotecas de 25 a 200 notas. Nas 15 aberturas da Home, o primeiro destaque com prévia apareceu entre 2238 e 3683 ms. A composição do editor levou de 271 a 663 ms a partir de `navigate()`.

## Metodologia

- APK debug de versão 0.13.9.b.2, código 44, com sondas `VibA06` e pacote `com.vibrancy.perf.audit`. A compilação partiu de uma cópia do checkout local em `ad7b568`, incluindo as alterações preexistentes. SHA-256 do APK de ensaio `3a4c96def0aae9fdbf383e9b6a35aa5e22b2a56acacd9923019f4daf6df0747e`.
- Bibliotecas independentes com 10, 25, 50, 100 e 200 arquivos Markdown privados. UUIDs correspondentes aos inteiros 1 a N, com o mesmo mtime. As notas curtas incluem texto e, em parte, formatação e tarefas. A nota longa tem 100 parágrafos, e a fixada contém tarefas e negrito. A semeadura por tar e `run-as` foi conferida pelos nomes dos N arquivos.
- **Home.** Três processos novos por N, com `am force-stop` e `am start -W`. A primeira rodada começa com índice SQLite vazio e as próximas duas reutilizam o índice persistido. `TotalTime` vem do Activity Manager. A sonda do destaque mede do início do processo à primeira composição aplicada com a prévia pronta. A janela de contagem das sondas termina 650 ms após detectar a prévia pronta e o fim de `reload()`. PSS é uma amostra de `dumpsys meminfo` por rodada. Uma captura foi feita em cada rodada.
- **Rolagem.** Um ensaio por combinação de N, fixação e fase, com índice persistido e reinício do processo para cada condição de fixação. Quatro gestos verticais da posição (360, 1300) até (360, 420) ao partir do topo. Na fase após o primeiro lote, os quatro gestos alternam direções entre y=1050 e y=650, começando com o primeiro índice visível ≥ 15. Gestos de 350 ms com intervalos de 600 ms. Sem fixação, o desempate por UUID e mtime mantém a mesma nota no destaque automático.
- **Quadros.** `gfxinfo reset` antes de cada fase. Para `Flags=0` e `0 < IntendedVsync < FrameCompleted < 2^61`, a duração em ms é `(FrameCompleted − IntendedVsync) / 10^6`. Os percentis usam o elemento de posição `round((n−1) × p)` após ordenar. Jank na tabela é a parcela da amostra acima de 16,7 ms. O buffer do `framestats` retém os quadros recentes, portanto a amostra pode cobrir só parte dos quatro gestos. O contador de jank agregado do Android usa outro critério.
- **Abertura.** Um par frio/quente para cada tipo de nota em cada N, com nota fixada e índice persistido. No frio, o editor ainda não foi aberto desde o início do processo e a Home já foi carregada. No quente, a mesma nota é aberta novamente após Voltar. O toque usa o centro dos limites do título visível obtido pelo `uiautomator`. O tempo externo vai do envio de `input tap` até o primeiro dump com “Voltar”. A sonda interna cobre de `navigate()` à atualização de estado e à composição do editor.

Os tempos refletem uma build de depuração com logs. A atividade concorrente e a ordem dos testes podem contribuir para a dispersão. Cada cenário de rolagem e cada célula de abertura são amostras individuais. O ensaio usa texto sintético sem imagens, vínculos ou teclado ativo.

## Exibição da Home

Cada linha mostra uma abertura com processo novo. Índices visíveis começam em zero. Os totais de cartões e prévias contam UUIDs distintos. O log bruto também fornece os eventos de recomposição.

| Notas | Rodada | Índice | TotalTime (ms) | Destaque pronto (ms) | Cards | Prévias | Prévias fora da tela¹ | Índices finais | PSS (MiB) |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 10 | 1 | vazio | 3557 | 3683 | 6 | 10 | 4 | 0, 1, 2, 3, 4 | 108,0 |
| 10 | 2 | persistido | 1857 | 2365 | 7 | 10 | 3 | 0, 1, 2, 3, 4 | 108,3 |
| 10 | 3 | persistido | 1723 | 2332 | 7 | 10 | 3 | 0, 1, 2, 3, 4 | 101,5 |
| 25 | 1 | vazio | 2956 | 3404 | 6 | 10 | 4 | 0, 1, 2, 3, 4 | 100,1 |
| 25 | 2 | persistido | 1924 | 2365 | 7 | 10 | 3 | 0, 1, 2, 3, 4 | 101,6 |
| 25 | 3 | persistido | 1784 | 2399 | 7 | 10 | 3 | 0, 1, 2, 3, 4 | 101,6 |
| 50 | 1 | vazio | 1902 | 2344 | 6 | 10 | 4 | 0, 1, 2, 3, 4 | 103,3 |
| 50 | 2 | persistido | 1903 | 2380 | 7 | 10 | 3 | 0, 1, 2, 3, 4 | 101,4 |
| 50 | 3 | persistido | 1882 | 2438 | 7 | 10 | 3 | 0, 1, 2, 3, 4 | 101,6 |
| 100 | 1 | vazio | 1924 | 2272 | 6 | 10 | 4 | 0, 1, 2, 3, 4 | 105,8 |
| 100 | 2 | persistido | 1872 | 2329 | 7 | 10 | 3 | 0, 1, 2, 3, 4 | 100,9 |
| 100 | 3 | persistido | 1939 | 2384 | 7 | 10 | 3 | 0, 1, 2, 3, 4 | 101,3 |
| 200 | 1 | vazio | 1846 | 2238 | 6 | 10 | 4 | 0, 1, 2, 3, 4 | 109,1 |
| 200 | 2 | persistido | 1824 | 2284 | 7 | 10 | 3 | 0, 1, 2, 3, 4 | 102,1 |
| 200 | 3 | persistido | 2040 | 2443 | 7 | 10 | 3 | 0, 1, 2, 3, 4 | 102,1 |

¹ Prévia preparada para um UUID que não apareceu em nenhuma amostra de índices visíveis da rodada.

Tempos de `reload()` em ms. A abertura da primeira página inclui o despacho para IO, a consulta e a validação de revisão dos cabeçalhos. Reconciliação inclui a varredura e, com índice vazio, a preparação e a gravação dos lotes.

| Notas | Primeira página¹ | Primeira publicação¹ | Reconciliação¹ | Reload¹ |
| --- | --- | --- | --- | --- |
| 10 | 1385 / 645 / 619 | 169 / 293 / 308 | 294 / 295 / 310 | 2294 / 1790 / 1816 |
| 25 | 1067 / 745 / 674 | 266 / 344 / 323 | 885 / 353 / 329 | 2832 / 1953 / 1922 |
| 50 | 807 / 743 / 769 | 275 / 361 / 239 | 881 / 370 / 243 | 2322 / 1902 / 1880 |
| 100 | 761 / 781 / 789 | 365 / 359 / 320 | 928 / 365 / 325 | 2065 / 1896 / 1855 |
| 200 | 733 / 742 / 963 | 283 / 379 / 338 | 1215 / 382 / 391 | 2534 / 1837 / 1980 |

¹ As amostras estão em ordem de execução, com índice vazio na primeira e persistido nas duas seguintes. A primeira publicação usa como referência o início da reconciliação.

## Rolagem

| Notas | Fixada | Fase | Índices alcançados | Quadros válidos | P50 (ms) | P95 (ms) | P99 (ms) | >16,7 ms | Prévias preparadas |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 10 | sim | topo | 0–9 | 120 | 15,1 | 99,4 | 163,2 | 40,8% | 0 |
| 10 | não | topo | 0–9 | 120 | 17,2 | 34,1 | 79,5 | 96,7% | 0 |
| 25 | sim | topo | 0–21 | 33 | 85,3 | 181,4 | 190,6 | 84,8% | 15 |
| 25 | sim | após lote | 13–23 | 87 | 32,8 | 75,3 | 79,1 | 93,1% | 0 |
| 25 | não | topo | 0–21 | 36 | 92,0 | 167,8 | 225,2 | 80,6% | 15 |
| 25 | não | após lote | 14–23 | 70 | 32,5 | 75,0 | 77,8 | 94,3% | 0 |
| 50 | sim | topo | 0–21 | 35 | 90,0 | 168,0 | 192,8 | 85,7% | 17 |
| 50 | sim | após lote | 14–24 | 103 | 31,7 | 67,7 | 83,6 | 97,1% | 3 |
| 50 | não | topo | 0–22 | 38 | 78,6 | 179,4 | 226,3 | 84,2% | 18 |
| 50 | não | após lote | 15–24 | 73 | 33,7 | 71,7 | 76,9 | 93,2% | 2 |
| 100 | sim | topo | 0–22 | 34 | 83,8 | 171,1 | 199,7 | 85,3% | 18 |
| 100 | sim | após lote | 16–24 | 96 | 29,6 | 71,2 | 76,8 | 92,7% | 2 |
| 100 | não | topo | 0–22 | 36 | 92,6 | 181,1 | 214,8 | 88,9% | 18 |
| 100 | não | após lote | 15–24 | 74 | 33,5 | 73,6 | 83,1 | 91,9% | 2 |
| 200 | sim | topo | 0–23 | 37 | 91,2 | 172,7 | 187,1 | 81,1% | 19 |
| 200 | sim | após lote | 17–26 | 120 | 26,8 | 69,0 | 81,1 | 90,8% | 3 |
| 200 | não | topo | 0–21 | 38 | 69,7 | 176,0 | 205,5 | 81,6% | 17 |
| 200 | não | após lote | 14–24 | 84 | 31,9 | 71,0 | 85,6 | 97,6% | 3 |

A biblioteca com 10 notas cabe no primeiro lote de 15.

## Abertura de notas

### Detecção externa

Toque até o primeiro dump com “Voltar”, em ms. Cada célula mostra frio / quente.

| Notas | Curta | Longa | Fixada |
| --- | --- | --- | --- |
| 10 | 2883 / 2709 | 2929 / 2689 | 3007 / 2673 |
| 25 | 2864 / 2666 | 2950 / 2827 | 3011 / 2799 |
| 50 | 2920 / 2687 | 2962 / 2936 | 2947 / 2816 |
| 100 | 2835 / 2761 | 2984 / 2898 | 2953 / 2835 |
| 200 | 2833 / 2643 | 2976 / 2813 | 2927 / 2855 |

### Sondas internas

A mediana até a composição do editor foi de 600 ms no frio e 504 ms no quente. Até a atualização do estado, as medianas foram de 110 e 86 ms, respectivamente.

Sondas em ms. Cada célula mostra início de navegação → atualização de estado, seguido de início de navegação → composição do editor.

| Notas | Curta fria | Curta quente | Longa fria | Longa quente | Fixada fria | Fixada quente |
| --- | --- | --- | --- | --- | --- | --- |
| 10 | 106 / 554 | 85 / 412 | 110 / 597 | 7 / 371 | 109 / 620 | 6 / 358 |
| 25 | 132 / 584 | 8 / 298 | 112 / 600 | 87 / 512 | 119 / 663 | 90 / 509 |
| 50 | 143 / 602 | 9 / 285 | 111 / 589 | 103 / 513 | 117 / 645 | 87 / 506 |
| 100 | 98 / 533 | 88 / 436 | 106 / 597 | 86 / 504 | 110 / 623 | 85 / 540 |
| 200 | 111 / 532 | 7 / 271 | 105 / 622 | 88 / 506 | 109 / 612 | 94 / 528 |

## Ranking e recomendações

1. **Rolagem da Home.** O P95 a partir do topo foi de **167,8–181,4 ms** com 25 a 200 notas. A sonda registrou 15–19 preparações de prévias por janela nesses tamanhos. Após o primeiro lote, o P95 ficou em 67,7–75,3 ms. Houve quadros lentos inclusive em janelas com zero preparações novas. Nos 52 quadros de cauda analisados, 48 gastaram mais da metade do tempo entre `IntendedVsync` e `DrawStart`. Essa região inclui espera por agendamento e trabalho da thread de UI. O ponto de investigação é a chegada de prévias e itens durante o gesto. O `LazyColumn` mede os cartões, e a entrega assíncrona da prévia muda o estado e pode alterar sua altura. A coleta também mostrou 3–4 prévias preparadas fora das posições observadas na Home inicial. Instrumente composição, medição e preparação com seções Perfetto em uma build profileable. Compare prefetch 0, 2 e 5 com o mesmo gesto e teste a reserva de altura da prévia enquanto a busca está pendente. Depois, use um percurso que exceda 48 UUIDs para avaliar a capacidade do cache separadamente. [RecentNotes e NoteCardContent](../app/src/main/java/com/vibrancy/android/VibrancyScreen.kt#L421) · [RecentPreviewCache](../app/src/main/java/com/vibrancy/android/RecentPreviewCache.kt#L19)
2. **Exibição da Home.** Com índice persistido, a primeira prévia apareceu em **2284–2443 ms**. A fase medida de primeira página levou 619–963 ms nessa condição, incluindo a abertura SQLite, a consulta ordenada, a validação de arquivos e o agendamento de IO. Com índice vazio, `reload()` preparou a fixada diretamente e a exibiu antes de concluir `reconcile()` em 5 rodadas. A reconstrução de 200 notas levou 1215 ms, contra 382 e 391 ms com o índice persistido. A paginação em memória avançou além de 15 na rolagem. `requestCachedPage()` atende outra janela, durante a reconciliação, e ficou sem eventos nos logs coletados. Separe a abertura do banco, a consulta e os `stat` em sondas próprias. Meça o custo de iniciar a varredura depois da primeira prévia pronta, preservando a verificação de revisões e a publicação progressiva. [NotesViewModel.reload e requestCachedPage](../app/src/main/java/com/vibrancy/android/NotesViewModel.kt#L360) · [NoteIndex](../app/src/main/java/com/vibrancy/android/NoteIndex.kt#L58) · [NoteCatalog.reconcile](../app/src/main/java/com/vibrancy/android/NoteCatalog.kt#L81)
3. **Abertura de notas.** O tempo até a composição do editor, a partir de `navigate()`, ficou entre **271 e 663 ms**. O campo da nota longa entregou 11.699 unidades UTF-16 ao parser. A chamada `parser.parse()` desse campo levou 19,6–31,1 ms. A primeira passagem de `MarkdownField` até `presentMarkdown` levou 29,2–42,0 ms para esse campo e 1,4–5,1 ms para o principal das notas curtas e fixadas. Esse trabalho explica parte do custo da primeira composição e se repete ao voltar e reabrir a nota. O restante inclui o carregamento no ViewModel, a subdivisão do corpo, a composição e o layout de texto. Instrumente `EditorSectionIndex.parse()` e a medição de texto antes de mudar o editor. Teste o reaproveitamento dos marcadores já analisados por revisão e seção com cache limitado, preservando seleção e mapeamento de offsets. Use o primeiro quadro do editor como métrica principal em uma rodada de confirmação. [NotesViewModel.navigate](../app/src/main/java/com/vibrancy/android/NotesViewModel.kt#L584) · [EmbeddedEditor](../app/src/main/java/com/vibrancy/android/NotePreviews.kt#L60) · [MarkdownField](../app/src/main/java/com/vibrancy/android/MarkdownField.kt#L156)

A cauda de rolagem considera os 5% mais lentos de cada arquivo, arredondados para baixo e com mínimo de um quadro. Para essa decomposição, foram usados quadros com a sequência `IntendedVsync ≤ Vsync ≤ DrawStart ≤ SyncQueued ≤ FrameCompleted`. O recorte localiza a maior parcela da latência no pipeline e deixa a atribuição por função para o trace. A fase após o lote começou nos índices informados no JSONL e os gestos de retorno puderam passar novamente pelo fim do lote anterior. O tamanho do gesto e o cache mais aquecido também mudam entre as duas fases. As amostras com e sem fixação apontam o mesmo problema de fluidez e servem para diagnosticar o fluxo, com uma observação por condição.

Em 30 aberturas, “Voltar” já estava presente no primeiro dump. Os valores de 2643 a 3011 ms são limites superiores que incluem a execução do ADB e a espera do `uiautomator`. Para separar leitura e composição, use as colunas internas.

## Evidências

[Coleta JSONL](../Temporario/perf-a06/brutos/medicoes.jsonl) · [Captura da Home com 10 notas](../Temporario/perf-a06/brutos/010-home-1-home.png) · [Script de coleta](../Temporario/perf-a06/ensaio.py)

Os arquivos lado a lado com o JSONL incluem os logs das sondas, as amostras de memória, os dumps do `uiautomator`, as capturas e os `framestats` por cenário.

## Limpeza verificada

O pacote sintético foi desinstalado, o XML de acessibilidade em `/data/local/tmp` foi removido e a listagem de `/sdcard/` coincidiu com a inicial. A instalação `com.local.notedesk.android` continuou presente. A cópia instrumentada foi removida do workspace. As mudanças preexistentes no checkout foram preservadas. [Log da verificação final](../Temporario/perf-a06/brutos/verificacao-final.txt)

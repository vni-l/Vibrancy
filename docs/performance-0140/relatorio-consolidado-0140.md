# Vibrancy · Relatório consolidado do ciclo 0.14.0

> Registro histórico do ciclo 0.13.9.b.N: os formatos e comandos atuais estão em [VERSOES.md](../../VERSOES.md).

11 de dezembro de 2026 · **NO-GO para lançamento** · [Matriz de aceite](09-validacao-final.md) · [Referência reproduzível](referencia-de-performance.md)

> [Análise dos testes executados e da melhoria de leitura regional](analise-testes-e-melhoria-regional.md)

## Identidade e arquitetura efetiva

| Campo | Estado auditado |
| --- | --- |
| Checkout | `test`, HEAD `ad7b56825388e816e11f6abf3f86806e6928c5ba`. Versão local `0.13.9.b.2`, código 44. A tag histórica no mesmo commit usa código 39. |
| Alterações locais de origem | `LibraryScreen.kt` e `VibrancyScreen.kt` incluem animação de expansão da Biblioteca e ações/diálogo de exclusão. Build, manifesto, splash, recursos de marca, README e imagens também têm alterações locais anteriores aos experimentos. O corpus, os testes e relatórios locais coexistem com essa origem. |
| Build | Gradle 9.3.1, AGP 9.1.1, Kotlin incorporado ao AGP, plugin Compose Compiler 2.2.10, Compose BOM 2025.05.01, SDK de compilação/alvo 37, mínimo 26, Build Tools 36.0.0 e bytecode Java 17. `packageUpdate` copia o APK de debug. Release padrão usa D8 sem R8 nem shrink de recursos. |
| Perfis | APK release do controle com `baseline.prof` e `baseline.profm` de bibliotecas. Projeto sem regras próprias integradas de Baseline ou Startup Profile. [Auditoria de distribuição](08-runtime-distribuicao.md) |
| Apresentação | Activity e ViewModel retêm estado e navegação. Compose usa `LazyColumn` em Recentes e no editor. O corpo contínuo mede um campo inteiro, enquanto tarefas e anexos usam itens próprios. A projeção da Home, os campos segmentados, a ponte nativa e a sessão experimental não foram integrados ao checkout. |
| Dados | Markdown e UUID como fonte de verdade, revisões para detectar alterações externas, escrita atômica, checkpoint recuperável e SQLite derivado. A primeira página tem 15 notas. O prefetch de cinco e o LRU de 48 entradas permanecem. |

[Hashes das fontes](../../Temporario/performance-0140/fontes.sha256) · [Hashes de build](../../Temporario/performance-0140/build.sha256) · [Propriedade dos estados](05-auditoria-arquitetural.md#arquitetura-e-propriedade)

## Evolução e comparações válidas

| Etapa | Evidência retida | Decisão ou efeito |
| --- | --- | --- |
| Referência física anterior | Em debug com sondas, primeiro destaque com prévia entre 2.238 e 3.683 ms. P95 de topo de 167,8–181,4 ms com 25–200 notas. | Diagnóstico da beta, com início e fim diferentes dos testes de apresentação release. [Referência debug](../desempenho-fisico-0.13.9.b.2.md) |
| 1 · Recentes | P95 de topo de 14,39/14,00 ms com 25/200 notas em ART `speed`. Controle integrado posterior sem sondas registrou 19,55/19,23 ms com as mesmas fontes, sob outras condições. | Preservar cache e prefetch. Altura reservada e prefetch menor foram rejeitados. [Recentes](../desempenho-etapa-01-recentes.md) · [Controle integrado](../desempenho-consolidado.md) |
| 2 · Home | Cartão persistido apresentado em medianas de 663/669 ms com 25/200 notas. Em diagnóstico de 200 notas, página em cerca de 22 ms de IO e 356 ms até publicação. Reconciliação com 1.000 notas em 552,5 ms para índice persistido e 2.955,0 ms para vazio. | Ganhos inconsistentes ao antecipar ViewModel e reaproveitar payload. Prioridade na travessia e publicação, preservando o repositório. [Home](../desempenho-etapa-02-home.md) |
| 3 · Editor | Com 200 notas e ART `speed`, curta fria/quente de 171,2/105,3 ms de commit e 100 parágrafos de 259,1/151,8 ms. Há recortes de layout e análise Markdown dentro da mesma travessia. | Cache de spans sem ganho consistente para a apresentação. A medição integral ficou como alvo. [Editor](../desempenho-etapa-03-editor.md) |
| 4 · Instalação e competição | Em instalação normal, 200 notas, P95 de 22,78–24,70 ms, deadlines de 10,53–14,29%. Braço `speed` do mesmo protocolo em 13,60–13,88 ms e 0% de deadlines perdidos, em ordem por blocos. PSS mediano da retomada de 81,33/95,62 MiB. | ART completo melhora esse recorte de rolagem e aumenta PSS. Referência de terceiros preparada sem medições de concorrentes. [Benchmark](04-benchmark-competitivo.md) |
| 5 · Auditoria | Strong skipping já ativo. Quatro shaders pertenciam ao quadro de conteúdo da nota fixada. O shader isolado de 154,3 ms ficou sem token associado. | Evitar atribuir custo gráfico ao compilador Kotlin ou aquecer o editor antes da Home sem teste causal. [Auditoria](05-auditoria-arquitetural.md) · [Estudos de caso](05-estudos-de-caso.md) |
| 6 · Laboratório | B levou o primeiro corpo de 10 mil caracteres de **322,89 para 180,67 ms** com 200 notas, 3/3 quadros associados por modo. Em 100 mil caracteres e 1.000/5.000 notas, o piloto foi de ≈4,2 s para 172–173 ms, com 634–660 MiB de PSS em B. | B valida a hipótese de reduzir trabalho visual, com lacuna de seleção e IME. A piorou a rolagem rápida e C serve de referência para fonte visível. Nenhuma candidata intermediária obteve aceite de produção. [Laboratório](06-laboratorio-arquitetural.md) |
| 7 · Integração | Sessão lógica experimental com controle de snapshots. 89 casos da referência e cinco dirigidos passaram. No A06, comparação funcional de seleção, substituição, histórico e reabertura em nota curta e 100 parágrafos, no campo contínuo. | A janela visual e a paridade de composição real do teclado continuam pendentes. [Integração](07-integracao-arquitetural.md) |
| 8 · Distribuição e runtime | R8 reduziu o APK sintético de **7,32 para 1,84 MB** e para **1,46 MB** com remoção de recursos. O A06 aplicou compilação parcial com perfil da Home. No par R8 em instalação comum, Startup separou o DEX e o cartão foi apresentado em **771,31/778,09 ms** sem/com Startup, uma passagem por braço e índice vazio. | O ganho de tamanho e a aplicação dos mecanismos foram demonstrados. Ganho sustentado em instalação normal, cobertura do editor e paridade funcional ainda estão pendentes. Nenhuma otimização de build foi integrada ao checkout. [Auditoria](08-runtime-distribuicao.md) |

Dentro do mesmo braço da Etapa 6, a referência normal da Home apresentou 528,0/531,4 ms com 25/200 notas. A diferença para os 663/669 ms da Etapa 2 pertence a protocolos, amostras e estados ART distintos. Os resultados da beta em debug, da instalação normal, de ART completo e de variantes instrumentadas permanecem séries separadas.

## Limites de escala observados

- **10, 50 e 100 notas.** A referência debug cobriu Home, rolagem e abertura de notas. Dez notas cabem no primeiro lote de 15. As mesmas bibliotecas não receberam uma matriz final release.
- **25 e 200 notas.** São os tamanhos com maior cobertura de Home, editor e Recentes. Foram observadas notas curtas, 100 parágrafos, blocos e Unicode. A escuta física da composição do IME e os ensaios de edição concorrente em Android ainda são lacunas.
- **500 notas.** A Etapa 2 inclui diagnóstico de catálogo/índice. A experiência completa de rolagem e alternância do editor não está qualificada nesse tamanho.
- **1.000 notas.** Houve paginação durante reconciliação ativa, abertura da Home em instalação normal e piloto de notas com 50/100 mil caracteres. A rolagem durante a reconciliação perdeu a maioria dos deadlines em uma janela diagnóstica. A apresentação normal de 100 mil caracteres excedeu quatro segundos no controle da Etapa 6.
- **5.000 notas.** Semeadura, acesso e primeira abertura foram verificados em massa sintética. A passagem de 50/100 mil caracteres tem uma amostra por condição. Uma célula da variante B em 50 mil ficou sem associação de apresentação. Ainda não há limite sustentável demonstrado para digitação, concorrência e sessões de 20–30 minutos.

[Bibliotecas menores](../desempenho-fisico-0.13.9.b.2.md) · [Catálogo](../desempenho-etapa-02-home.md#escalabilidade-do-catálogo) · [Piloto 1.000/5.000](06-laboratorio-arquitetural.md#escala-do-editor)

## Integridade e estabilidade

| Grupo | Verificação existente | Lacuna do aceite físico |
| --- | --- | --- |
| Catálogo, paginação e escrita | JVM cobre mutação sobre snapshot antigo, alteração externa, cache por revisão, falha de gravação do índice e retomada. A06 percorreu primeira expansão e retorno com prévias, inclusive sob reconciliação de 1.000 notas. | Escrita concorrente à paginação e edição durante reconciliação com verificação dos bytes e do índice em Android. |
| Markdown e recuperação | JVM cobre bytes e whitespace, UUID, revisão obsoleta, gravação atômica, cópia após conflito, aplicação de checkpoint e ZIP com Markdown e anexos. | Encerramento do processo em pontos de interrupção, importação, exclusão e exportação seguida de importação dos Markdown extraídos via SAF. O importador Android atual aceita Markdown avulso. Restauração direta de ZIP não está implementada. |
| Editor, teclado e acessibilidade | A06 verificou histórico, tarefas e reabertura na Etapa 3. Etapa 7 confirmou igualdade de bytes em substituição integral com seleção física por teclas. JVM cobriu Unicode misto, spans e offsets UTF-16. | Composição real do IME, seleção contínua entre regiões, TalkBack, formatação incompleta e cursor em sessões extensas. A prova da Etapa 7 usa o campo contínuo atual. |
| Recursos e degradação | PSS e heap em janelas curtas, perfis e traces pontuais, piloto de dez aberturas extensas. Não há falha comprovada de integridade nos percursos aceitos. | Sessões de 20–30 min com PSS ao longo do tempo, frequência de GC, CPU e térmica. O pico, o residual e a raiz do excesso nativo ainda precisam de atribuição. |

[Resultados JVM e aparelho da Etapa 3](../desempenho-etapa-03-editor.md#integridade-em-aparelho) · [Prova da Etapa 7](07-integracao-arquitetural.md#ensaio-funcional-no-galaxy-a06) · [Formato e exportação](../../README.md)

## Competição e distribuição

O desenho competitivo tem 12 jornadas e separa biblioteca de títulos, prévias, Markdown em fonte, leitura e edição híbrida. As evidências públicas orientam quais pares fazem trabalho equivalente. Como nenhum concorrente foi ensaiado neste aparelho e corpus, as células de superioridade, equivalência e inferioridade permanecem sem observação comparável. [Matriz competitiva da Etapa 4](04-benchmark-competitivo.md#matriz-de-funcionalidades-e-equivalência)

A trilha de lançamento continua na beta existente. Nenhuma numeração, promoção, assinatura definitiva, publicação ou alteração no código de distribuição foi usada para fechar o ciclo. [Critérios de lançamento](09-validacao-final.md#decisão-de-lançamento)

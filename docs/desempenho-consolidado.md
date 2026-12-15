# Referência de desempenho do Vibrancy

10 de dezembro de 2026 · Vibrancy 0.13.9.b.2, código 44 · Galaxy A06 SM-A065M, Android 16

## Referências das três etapas

| Área | 25 notas | 200 notas |
| --- | ---: | ---: |
| Recentes, P95 de duração dos quadros na rolagem de topo | 14,39 ms | 14,00 ms |
| Home, primeiro cartão com conteúdo desde `onCreate`, índice persistido | 663 ms | 669 ms |

Recentes usa prefetch de cinco itens e LRU de 48 entradas. A altura reservada e as janelas de 0 e 2 itens foram rejeitadas. A Home publica a primeira página e reconcilia o SQLite com os Markdown. Antecipar o ViewModel e reaproveitar o payload da primeira prévia ficaram isolados por regressões de rolagem. O Markdown permanece como fonte de verdade. [Etapa 1](desempenho-etapa-01-recentes.md) · [Etapa 2](desempenho-etapa-02-home.md)

## Protocolo de reprodução

Use a massa sintética com 25 e 200 notas, o Galaxy A06 autorizado e exclusivamente o pacote `com.vibrancy.perf.audit`. Fixe ART em `speed` no APK release/profileable, preserve as animações e verifique estado térmico, energia, fonte, densidade e resolução. Use a configuração de 720 × 1600, 320 dpi, 60 Hz e fonte 0,9 para reproduzir as referências. Guarde hashes do APK e da origem, versão do aparelho, logs e traces. Compare abertura da Home com SQLite vazio e persistido. Depois de chegar a primeira prévia, registre os gestos de topo, continuação e volta em janelas distintas. No editor, espere pela Home, abra uma nota num processo em que o editor ainda não rodou e reabra a mesma nota após voltar. Correlacione o primeiro desenho do conteúdo com seu quadro de apresentação no SurfaceFlinger. Verifique separadamente a edição com entrada real. [Reprodução de Recentes](desempenho-etapa-01-recentes.md#reprodução) · [Reprodução da Home](desempenho-etapa-02-home.md#reprodução) · [Sondas do editor](desempenho-etapa-03-editor.md#referência-e-protocolo)

## Verificação da Home e de Recentes

| Cenário | 25 notas | 200 notas |
| --- | ---: | ---: |
| Home, prévia pronta desde `onCreate`, índice vazio | 1.543,97 ms | 873,04 ms |
| Home, cartão apresentado, índice vazio | 1.758,84 ms | 947,20 ms |
| Home, prévia pronta, índice persistido | 580,12 ms | 574,49 ms |
| Home, cartão apresentado, índice persistido | 697,23 ms | 690,17 ms |
| Home, reconciliação com índice persistido | 97,62 ms | 156,85 ms |
| Recentes, P95 de topo no APK com sondas | 19,15 ms | 18,46 ms |
| Recentes, P95 de continuação no APK com sondas | 16,75 ms | 17,48 ms |
| Recentes, P95 de volta no APK com sondas | 15,03 ms | 16,32 ms |

A verificação compacta registrou uma abertura por condição da Home. Com o índice persistido, a diferença em relação às medianas da Etapa 2 foi de 5,1% com 25 notas e 3,2% com 200. As aberturas de índice vazio ocorreram em ordem fixa, após semear cada biblioteca. A primeira abertura após instalar o APK pode carregar recursos gráficos ainda fora do cache. A comparação entre tamanhos com índice vazio exige repetição com essa condição controlada. A segunda passagem de rolagem cruzou o primeiro lote de 15 nas duas bibliotecas. O gesto de volta trouxe os cartões anteriores com prévias visíveis. [Amostras da Home e Recentes](../Temporario/perf-etapa-03/brutos/matriz/integrada)

## Editor

| Caso | 25 notas, frio → quente | 200 notas, frio → quente |
| --- | ---: | ---: |
| Curta sem fixação, commit do quadro com conteúdo | 177 → 78 ms | 171 → 105 ms |
| Fixada com tarefas, commit do quadro com conteúdo | 229 → 121 ms | 220 → 121 ms |
| 100 parágrafos, commit do quadro com conteúdo | 264 → 203 ms | 259 → 152 ms |

As medianas vêm da matriz inicial de três rodadas por caso. O FrameTimeline confirmou a apresentação em parte das aberturas. O relatório específico mostra seus tempos, a dispersão, os quadros descartados e o teste de edição com entrada real. A compilação de shaders causou a longa espera inicial registrada no piloto. Em notas de 100 parágrafos, a subcomposição e a medição do campo inteiro continuaram relevantes. Reutilizar os spans acelerou a análise, mas a redução até a apresentação variou entre blocos e a abertura fria não melhorou. O checkout continua com o mesmo editor. [Etapa 3](desempenho-etapa-03-editor.md)

Os 95 testes locais integrados passaram. Os testes reutilizados verificaram o limite do cache, a invalidação por revisão, o cancelamento, a paginação em lotes e o reconciliador após alteração externa. O ensaio físico percorreu a primeira expansão de Recentes, a volta com prévias, os índices vazio e persistido da Home e as aberturas a frio e a quente do editor. A checagem física do editor também cobriu edição, histórico, tarefas e reabertura. A concorrência entre alteração e reconciliação foi exercitada nas verificações locais. [Testes e resultados brutos](../Temporario/perf-etapa-03/brutos)

### Verificação da diferença em Recentes

| P95 mediano da rolagem de topo | 25 notas | 200 notas |
| --- | ---: | ---: |
| Duração do quadro, Etapa 1 | 14,39 ms | 14,00 ms |
| Duração do quadro, controle atual sem sondas | 19,55 ms | 19,23 ms |
| Duração CPU, Etapa 1 → controle | 11,27 → 16,31 ms | 10,91 → 16,50 ms |
| Espera até `doFrame`, Etapa 1 → controle | 2,59 → 3,06 ms | 2,37 → 2,67 ms |

As duas rodadas de controle por tamanho confirmaram a diferença mesmo após remover as sondas da interface. O aumento concentrou-se na produção do quadro, que inclui composição, desenho e travessia na interface. O P95 da travessia em Main passou de 5,88 para 8,83 ms com 25 notas e de 6,22 para 8,33 ms com 200. As fontes de produção continuam iguais às da Etapa 1. O controle usou a massa equivalente, outro mecanismo de semeadura e bateria USB a 90% em vez de 4% na amostra histórica. Frequências e carga concorrente do aparelho não foram controladas em detalhe. A diferença de execução se reproduziu, mas a causa específica da variação de tempo na produção dos quadros ficou em aberto. A tentativa de repetir o APK histórico expirou na instalação e a retomada parou na abertura da build antiga de semeadura. [Controle sem sondas](../Temporario/perf-etapa-03/brutos/recentes-controle/resumo.txt) · [Referência histórica de Recentes](desempenho-etapa-01-recentes.md#referência-física)

A verificação compacta da candidata também mediu o primeiro cartão persistido em 785 ms com 25 notas e em 619 ms com 200, contra 697 e 690 ms na referência atual. Com 25 notas, aproximadamente 61 dos 88 ms de diferença apareceram antes de publicar a primeira página, quando o cache experimental do editor ainda estava vazio. A direção se inverteu com 200 notas. Essa passagem de uma rodada por condição localiza a diferença antes da preparação do editor e deixa a variação da Home em aberto. [Séries da candidata](../Temporario/perf-etapa-03/brutos/confirmacao-cache/integrada/resumo.txt)

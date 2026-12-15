# Análise dos testes e da melhoria regional

11 de dezembro de 2026 · Ciclo de performance 0.14.0

Esta análise reúne as execuções de testes automatizados registradas nas etapas de laboratório e integração, os recortes físicos relevantes e a melhoria que surgiu da última inspeção do editor. Ela não declara uma candidata aprovada: o código de produção continua inalterado e não há ganho de latência medido para a prova regional.

## Contagem verificável de testes

Os números abaixo contam casos automatizados executados em cada snapshot, incluindo casos repetidos entre snapshots. Eles não representam o mesmo número de testes independentes.

| Execução | Casos aprovados | Composição registrada |
| --- | ---: | --- |
| Referência isolada da Etapa 7 | 89 | Suíte de referência, 17 suítes, sem falhas ou casos ignorados |
| Laboratório de apresentação da Etapa 6 | 92 | Os 89 de referência e três verificações dirigidas ao laboratório |
| Sessão lógica da Etapa 7 | 94 | Os 89 de referência e cinco casos dirigidos de seleção, IME modelado, UTF-16, snapshot e persistência |
| Leitura regional da Etapa 7 | 97 | Os 94 da sessão e três casos dirigidos à divisão, conteúdo renderizado e mapeamento de offsets |
| Controle de build da Etapa 8 | 92 | Os 89 de referência e três verificações do laboratório |
| **Execuções de casos somadas nestes cinco registros** | **464** | Soma das execuções; não são 464 casos únicos |

A suíte-base de 89 casos reaparece. As verificações do laboratório também são repetidas no controle da Etapa 8. Portanto, a soma 464 mede trabalho de execução registrado, não cobertura distinta. O número atual da prova regional é **97 casos aprovados**. Não se deve somar esse número aos seus antecedentes para alegar cobertura nova.

O lint da referência e da sessão terminou sem ocorrências. Na Etapa 8, debug e release registraram zero erros e dois avisos pertencentes ao pacote sintético. Esses resultados verificam compilação e regras estáticas, não a experiência física.

### Verificações físicas diretamente relacionadas

- **Sessão de edição:** quatro combinações foram aceitas no A06 — nota curta e nota de 100 parágrafos, cada uma no controle e na ponte da sessão. Em cada comparação, foram exercitados seleção, substituição, Desfazer, Refazer e reabertura; a nota longa usou duas ações de histórico em cada direção. O roteiro teve tentativas anteriores corrigidas antes de aceitar esses resultados.
- **Leitura regional:** uma passagem física abriu a nota sintética de 100 parágrafos em 17 regiões, rolou até uma região posterior e confirmou a gravação de uma letra sem alterar o restante do Markdown. O primeiro roteiro falhou apenas na expectativa do limite, pois ignorou uma linha em branco; o offset salvo, 1.421, correspondia ao início válido da região observada. A repetição com o limite corrigido foi interrompida pelo estado térmico antes de instalar o pacote.
- **Runtime e distribuição:** oito condições foram registradas na triagem do A06. Cada braço teve uma passagem, sem balanceamento suficiente para separar efeito do APK, instalação e ordem. A etapa confirmou instalação/aplicação dos perfis em condições específicas e diferenças de tamanho; não confirmou benefício de desempenho sustentável.

Esses recortes são contagens por jornada ou condição. Tentativas de automação, quadros individuais, consultas e eventos de digitação não são tratados como testes independentes. As etapas 1–6 também contêm séries de benchmark com tamanhos, estados ART e protocolos diferentes; elas não formam uma única contagem agregável de “testes totais”. Os detalhes e as amostras permanecem nos relatórios por etapa.

## O que os benchmarks já demonstraram

| Evidência | Resultado | Leitura correta |
| --- | --- | --- |
| Home, 25/200 notas, Etapa 6 | 528,0/531,4 ms no controle; a projeção ficou em 527,6/504,3 ms. A rolagem rápida piorou de P95 38,95 para 41,82 ms. | A pequena melhora de abertura foi instável e veio com regressão de rolagem; variante rejeitada. |
| Editor, 100 parágrafos, Etapa 6 | Commit mediano: 269,55 ms no controle e 194,74 ms em B, três rodadas por modo. | Há potencial em limitar o trabalho visual, mas B fragmenta a entrada e não preserva seleção/IME contínuos entre campos. Não é candidata funcional. |
| Editor, 10.000 caracteres, Etapa 6 | Apresentação associada: 322,89 ms no controle e 180,67 ms em B, três rodadas por modo. | Sinal experimental de menor custo de apresentação; não prova que a leitura regional atual tenha o mesmo ganho. |
| Editor, 100.000 caracteres, Etapa 6 | Abertura do controle em torno de 4,2 s; B em 172–173 ms, uma observação por condição e PSS de 634–660 MiB. | Diferença grande, mas com baixa repetição, consumo de memória alto e paridade de edição incompleta. |
| Build/runtime, Etapa 8 | R8 reduziu APK sintético de 7,32 para 1,84 MB; Startup rearranjou DEX, mas uma comparação de cartão foi 771,31/778,09 ms sem/com Startup. | Tamanho e ordenação do DEX mudaram; não foi demonstrada melhora de inicialização. Nada foi integrado. |

Os resultados de ART `speed`, instalação normal, debug instrumentado e modos sintéticos pertencem a séries distintas. Não devem ser comparados como se medissem o mesmo artefato nas mesmas condições. O aceite final permanece **NO-GO** conforme a [Etapa 9](09-validacao-final.md).

## Melhoria identificada: materializar apenas as regiões de leitura visíveis

O custo que motivou a mudança está no corpo Markdown contínuo. O editor atual passa o corpo integral a um campo que calcula apresentação e geometria para o documento inteiro. As etapas anteriores localizaram trabalho alto em medição/layout para notas longas e mostraram que separar campos reduz esse custo, mas perde a continuidade da seleção e da composição do teclado.

A prova regional atual reduz o escopo de forma mais segura para **leitura**. Em um corpo contínuo longo, sem tarefas, anexos ou vínculos incorporados, ela divide o texto em regiões de aproximadamente 650 unidades UTF-16, procurando limites de linha. Cada região mantém seu intervalo absoluto no Markdown. O `LazyColumn` só compõe as regiões próximas da janela de rolagem e o parser/mapeamento Markdown existente apresenta o conteúdo de cada uma.

No A06, a nota sintética tinha 11.698 unidades UTF-16. A divisão produziu 17 regiões; a primeira teve 700 unidades. O primeiro trecho menor que o documento inteiro é evidência direta de divisão do conteúdo apresentado, não uma medição de tempo, memória total ou ganho percentual. Uma linha individual maior que o limite continua indivisível para preservar texto e offsets.

Quando o leitor toca numa posição, o mapeamento converte o offset visual local no offset UTF-16 absoluto da fonte. A prova então transfere foco ao editor contínuo existente, ao mesmo `NotesViewModel`, histórico e persistência. O ensaio físico confirmou uma inserção numa região posterior e bytes restantes intactos. A partir dessa transferência, o campo atual volta a materializar o corpo completo; portanto, a digitação longa ainda paga o custo antigo.

### Como funcionaria a evolução para edição regional contínua

O próximo desenho manteria **um documento lógico e uma sessão de entrada**, enquanto separa disso as unidades visuais descartáveis:

1. **Fonte integral única.** O Markdown completo permanece a autoridade em memória e em disco. UUID, revisão, checkpoint, rascunho, gravação atômica e exportação continuam nos componentes atuais; não se cria um novo banco nem se salva cada região como documento.
2. **Índice de apresentação.** Um índice efêmero guarda limites de blocos/linhas e os intervalos absolutos UTF-16. Ele identifica as regiões visíveis e próximas, sem modificar o texto original. Separadores CRLF, linha final vazia, emojis, combinantes, texto bidi e delimitadores Markdown precisam conservar posições exatas.
3. **Janela visual virtualizada.** A lista materializa layout e spans apenas para regiões visíveis e uma pequena margem de prefetch. Rolar descarta layouts fora da janela. Editar uma região atualiza seu texto visual e os offsets seguintes; alterações em limites de linha podem dividir, juntar ou deslocar regiões.
4. **Uma seleção global.** Cursor, seleção dirigida/invertida e composição do IME são offsets do documento completo, nunca estados separados por cartão. Toques e gestos na região convertem coordenadas em offsets globais. A rolagem mantém a seleção/cursor ancorados quando a janela visual é reconstruída.
5. **Entrada do teclado desacoplada da pintura.** O IME precisa continuar enxergando uma única sequência lógica antes/depois do cursor. Os eventos de inserir, apagar, substituir seleção e confirmar composição aplicam operações por intervalo à sessão integral; o renderizador redesenha apenas as regiões afetadas e a janela visível. A API concreta para essa ponte deve ser validada num protótipo Compose/Android; usar campos de texto independentes por região repetiria a falha de B.
6. **Histórico e persistência sem bifurcação.** Cada operação é enviada ao histórico global existente e ao mesmo fluxo de rascunho/revisão. Undo/redo restaura conteúdo e seleção globais. Salvamentos atrasados ou reconciliação externa não podem aplicar uma operação feita contra snapshot obsoleto.
7. **Acessibilidade contínua.** TalkBack precisa navegar pelo documento na ordem correta e permitir ações de seleção/edição com posições globais. O modelo semântico não pode anunciar cada janela como se fosse um documento independente nem tornar conteúdo fora da janela inacessível.

Essa separação poderia cortar medições, objetos `TextLayout` e recomposições referentes a parágrafos fora da tela. Não se espera que reduza a memória da fonte integral nem a medição de uma linha extraordinariamente longa. O índice de offsets também tem custo. O benefício total — especialmente tecla→pixel e primeiro quadro — ainda precisa ser medido contra a versão anterior, em curta e longa, com IME real e rolagem.

## Escopo já comprovado e lacunas

| Estado | O que há de evidência |
| --- | --- |
| Implementado somente na prova | Divisão de texto em regiões de leitura, renderização lazy por região, parser atual, conversão de toque para offset absoluto e transferência ao campo integral. |
| Testado em JVM | Preservação de texto e spans/formatos; limites de linha, CRLF, linha gigante e offset visível→global; casos UTF-16 cobertos na sessão lógica. São 97 casos na suíte da prova regional. |
| Verificado no A06 | Abrir 100 parágrafos em 17 regiões, rolar, inserir uma letra numa região posterior, salvar e confirmar preservação do resto do arquivo. |
| Não demonstrado | Edição mantendo viewport regional ativo; IME físico com composição entre limites; seleção contínua entre regiões; cursor após divisão/junção de regiões; TalkBack equivalente; exportação enquanto edita; conflito de revisão/edição concorrente no aparelho; melhoria de latência, jank ou PSS. |
| Não integrado | Nenhum arquivo de produção, configuração de build, número de versão ou candidata `0.13.9.b.N` foi alterado por esta melhoria. |

## Próxima decisão técnica

A melhoria com resultado físico já identificável é a **abertura e rolagem de leitura por regiões**. Ela pode beneficiar a leitura de notas longas, mas ainda não tem benchmark A/B de tempo. A otimização que motivou o ciclo de notas grandes — digitar sem medir/layoutar o documento inteiro — requer a sessão lógica única acima. Para avançar, o protótipo deve manter a edição dentro da janela virtualizada e fechar primeiro as lacunas de integridade/IME; depois disso, uma série curta e controlada pode decidir se vale ampliar o escopo. Até lá, a prova regional não deve ser descrita como solução de desempenho de edição nem como arquitetura aprovada.

## Fontes

- [Laboratório da Etapa 6](06-laboratorio-arquitetural.md)
- [Integração e ensaio regional da Etapa 7](07-integracao-arquitetural.md#abertura-regional-para-leitura)
- [Distribuição e runtime da Etapa 8](08-runtime-distribuicao.md)
- [Validação final da Etapa 9](09-validacao-final.md)
- [Relatório consolidado](relatorio-consolidado-0140.md)

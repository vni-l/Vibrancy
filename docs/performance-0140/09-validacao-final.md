# Etapa 9 · Validação final da 0.14.0

> Registro histórico do ciclo 0.13.9.b.N: os formatos e comandos atuais estão em [VERSOES.md](../../VERSOES.md).

11 de dezembro de 2026 · Galaxy A06 SM-A065M, Android 16

## Decisão de lançamento

**NO-GO.** A referência disponível excede limites obrigatórios da Home, do editor e de rolagem. A abertura de documentos extremos apresenta pausas de segundos. A latência de entrada em documentos longos e a integridade dos fluxos concorrentes continuam sem validação física suficiente. Também não existe um artefato aprovado que reúna arquitetura e configuração de distribuição de uma candidata à 0.14.0.

O estado julgado é `0.13.9.b.2`, `versionCode 44`, branch `test`, HEAD `ad7b56825388e816e11f6abf3f86806e6928c5ba`, incluindo as alterações locais de Biblioteca, diálogo de exclusão, manifesto, splash e marca. O mesmo HEAD publicado originalmente identifica código 39. Os 78 hashes de fontes/recursos e seis de build distinguem o checkout usado do commit isolado. A produção usa o editor Compose atual e seu campo contínuo para corpo sem blocos especiais. A janela segmentada da Etapa 6 e a sessão da Etapa 7 pertencem ao laboratório. A configuração distribuível auditada usa D8 sem minificação ou remoção de recursos, com perfis transitivos e sem perfil próprio ou Startup Profile integrado. [Protocolo](protocolo.md) · [Identidade e configuração](relatorio-consolidado-0140.md) · [Execução reproduzível](referencia-de-performance.md)

## Requisitos e evidências

Classificações aplicadas à referência disponível. Os tempos históricos medem a condição indicada na evidência. Aceitar uma futura candidata exige repetir o protocolo com o seu próprio artefato.

| Requisito da Etapa 4 e do aceite final | Classificação | Evidência e limite |
| --- | --- | --- |
| Primeiro cartão útil apresentado ≤350 ms desde `onCreate`, índice persistido | **Não atingida** | Controle da Etapa 6 em instalação normal sintética, medianas de **528,0 / 531,4 ms** com 25/200 notas, três rodadas por tamanho. [Home](06-laboratorio-arquitetural.md#home-e-recentes) |
| Commit de nota curta fria ≤100 ms desde `navigate()` | **Não atingida** | Etapa 3 em ART `speed`, **171,2 ms** com 200 notas. Triagem normal da Etapa 6, **141,2 ms** em uma abertura. [Editor](../desempenho-etapa-03-editor.md) · [Triagem normal](06-laboratorio-arquitetural.md#notas-curtas-interativas-e-unicode) |
| Commit frio de 100 parágrafos ≤150 ms | **Não atingida** | Controle em instalação normal da Etapa 6, **269,55 ms** com 25 notas. B chegou a **194,74 ms** com três rodadas e lacuna de seleção/IME. [Nota de 100 parágrafos](06-laboratorio-arquitetural.md#editor-com-100-parágrafos-e-25-notas) |
| Commit de curta reaberta ≤70 ms | **Não atingida** | Etapa 3, **105,3 ms** com 200 notas em ART `speed`. Falta série equivalente em instalação normal para qualificar um novo artefato. [Matriz fria e quente](../desempenho-consolidado.md#editor) |
| Duração real de quadro com P95 <16,7 ms a 60 Hz | **Não atingida** | Etapa 4 em instalação normal, 200 notas, medianas de **22,78–24,70 ms** em três gestos. A Etapa 1 e o braço `speed` da Etapa 4 atingiram o limite em recortes próprios. [Comparação ART](04-benchmark-competitivo.md#medições-e-cobertura) |
| Menos de 5% de deadlines perdidos | **Não atingida** | Na mesma matriz de instalação normal, medianas de **10,53–14,29%**. A reconciliação com 1.000 notas apresentou 50/53 quadros com overrun positivo em um diagnóstico separado. [Rolagem em instalação normal](04-benchmark-competitivo.md#medições-e-cobertura) · [Reconciliação](../desempenho-etapa-02-home.md#paginação-e-retomada-no-aparelho) |
| Entrada em 50 mil caracteres com P50 ≤50 ms, P95 ≤100 ms, 30 eventos a 8 Hz, texto exato | **Inconclusiva** | Inserção verificada perto do início em passagem exploratória. Um quadro correlacionado durou **1.011,4 ms** em 14/24 quadros associados. Falta vincular cada tecla à primeira apresentação e testar as três posições. [Documentos extensos](04-benchmark-competitivo.md#piloto-dos-documentos-extensos) |
| Escala até 5.000 notas e 100 mil caracteres | **Parcialmente atingida** | Bibliotecas e aberturas sintéticas até o limite foram demonstradas. Com 5.000 notas, o controle apresentou 100 mil caracteres em **4.262,4 ms** e amostrou **684,9 MiB** de PSS. Uma rodada por condição. Falta estabilidade sob edição, rolagem e sessão longa. [Escala](06-laboratorio-arquitetural.md#escala-do-editor) |
| Integridade completa dos dados e fluxos de edição | **Parcialmente atingida** | JVM cobre escrita atômica, revisão, rascunho, índice e bytes exportados. No A06, controle e prova do editor contínuo preservaram os bytes ao substituir, desfazer, refazer e reabrir em notas curta e de 100 parágrafos. Falta validação em aparelho de IME entre regiões, escrita durante paginação/reconciliação, interrupção, e exportação seguida de reimportação compatível. [Integridade](relatorio-consolidado-0140.md#integridade-e-estabilidade) |
| Launcher→cartão apresentado ≤500 ms | **Inconclusiva** | `TotalTime` começa e termina em marcos diferentes. A correlação do cartão na Etapa 6 começa em `onCreate`, sem origem externa no toque do launcher. [Método](06-laboratorio-arquitetural.md#método-e-desfechos) |
| Toque→corpo apresentado ≤150/220/120 ms, curta fria/longa fria/curta quente | **Inconclusiva** | O ciclo correlacionou parte dos quadros a partir de `navigate()`. A origem temporal do requisito externo ainda precisa de pareamento ao evento de toque. [Metas e protocolo](04-benchmark-competitivo.md#metas-propostas-para-a-0140) |
| Manter orçamento de entrada em 100 mil caracteres no início, meio e fim | **Inconclusiva** | A repetição de digitação foi prejudicada pelo estado térmico. As aberturas de escala medem outro desfecho. [Limites em 100 mil](04-benchmark-competitivo.md#piloto-dos-documentos-extensos) |
| Residual ≤20 MiB após três ciclos e sem tendência crescente | **Inconclusiva** | O piloto teve **+413,5 MiB** após dez visitas e 30 s. A fotografia demonstra risco, com repetição insuficiente para aplicar o limiar dos três ciclos. [Memória](04-benchmark-competitivo.md#memória-após-navegação-repetida) |
| Pico durante reconciliação de 1.000 notas e origem do shader frio | **Inconclusiva** | Há janelas de IO, Main e quatro compilações correlacionadas a um quadro de conteúdo. Faltam pico amostrado e identificação da operação visual responsável. [Auditoria](05-auditoria-arquitetural.md#renderthread-e-shaders) |

## O que bloqueia uma nova decisão

1. Retomar a fronteira do editor da Etapa 7. Manter uma sessão única enquanto a apresentação limita a área medida. Verificar seleção/IME contínuos, bytes, revisão e checkpoint em edição concorrente. Confirmar o ganho em notas curtas e longas com latência tecla→pixel e acompanhar pico e residual de memória nativa.
2. Isolar o tempo da primeira travessia da Home e o P95 durante reconciliação, preservando paginação de 15, prefetch de cinco, a nota fixada e o cache por revisão. A variante de projeção que piorou a rolagem fica descartada.
3. Fechar o ensaio da Etapa 8 sob instalação normal e parcial baseada em perfil, escolhendo alterações que se sustentem no APK inteiramente qualificado. Repetir as jornadas e os limites na mesma candidata. Para concorrentes, as instalações continuam sujeitas à autorização específica do protocolo.

As comparações competitivas seguem sem ranking. O ciclo estabeleceu corpus, alvos e condições equivalentes por jornada, com medidas do Vibrancy. Obsidian e Joplin são comparadores para edição híbrida, Markor e Acode para edição de fonte ou texto longo. Nenhum resultado disponível define domínio, empate ou inferioridade entre aplicativos no mesmo aparelho. [Desenho competitivo](04-benchmark-competitivo.md#matriz-de-funcionalidades-e-equivalência) · [Registro consolidado](relatorio-consolidado-0140.md)

## Verificação de encerramento

As fontes e entradas de build ainda conferem com os 84 hashes da referência. `git diff --check` passou. O controle sintético release da Etapa 8 passou em 92 testes JVM, dos quais três são do laboratório. Lint de debug e release concluiu com zero erros e dois avisos que pertencem ao APK sintético. Os quatro relatórios desta entrega registram a decisão e as evidências. A produção e os dados reais foram preservados pelo uso exclusivo do pacote sintético. A ausência do pacote e dos dumps do ensaio foi aferida no A06 após a limpeza. O pacote real permaneceu no mesmo caminho. [Estado do Git](../../Temporario/performance-0140/etapa-08/git-validacao.txt) · [Testes e lint](../../Temporario/performance-0140/etapa-08/apks/d8-controle-gradle.log) · [Limpeza final](../../Temporario/performance-0140/etapa-08/limpeza-final.txt)

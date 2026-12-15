# Etapa 5 · Estudos de caso técnicos

10 de dezembro de 2026 · [Auditoria arquitetural do Vibrancy](05-auditoria-arquitetural.md)

Os casos foram examinados como fontes de técnicas e controles experimentais. A implementação pública, relatos de mantenedores e documentação de API têm alcances diferentes. Nenhum número desses projetos foi usado como benchmark equivalente ao Vibrancy no A06. As referências de licença descrevem os componentes examinados. Adoção de código ou dependência exige revisão da licença aplicável ao artefato, de componentes transitivos e autorização do projeto.

## AndroidX Compose e AndroidView

**Versão e licença.** A referência local usa Compose BOM `2025.05.01` e plugin Compose do Kotlin `2.2.10`, com strong skipping confirmado em compilação. Código AndroidX sob Apache-2.0. A documentação das APIs descreve o mecanismo, e o relatório local confirma as opções usadas neste checkout. [Licença do AndroidX](https://github.com/androidx/androidx/blob/androidx-main/LICENSE.txt) · [BOM](https://developer.android.com/develop/ui/compose/bom) · [Strong skipping](https://developer.android.com/develop/ui/compose/performance/stability/strongskipping) · [Relatório local](../../Temporario/perf-etapa-05/compilador/app/build/compose-auditoria/metrics/release/app-module.json)

**Problema e técnica.** A fase em que se lê um estado determina quais fases precisam ser reiniciadas. Com strong skipping, parâmetros instáveis são comparados por identidade e lambdas podem ser memorizadas. Listas preguiçosas materializam itens, com chave e tipo para reaproveitamento. A fronteira do item define até onde isso ajuda. Um único campo de documento continua sendo uma única unidade de medição para a lista. Em interoperabilidade, a View tem seu próprio ciclo. `factory` estabelece a instância, `update` sincroniza propriedades e `onRelease` permite liberar recursos. A reutilização em listas exige tratamento explícito de `onReset`. [Fases](https://developer.android.com/develop/ui/compose/phases) · [Listas e chaves](https://developer.android.com/develop/ui/compose/lists) · [Views em Compose](https://developer.android.com/develop/ui/compose/migrate/interoperability-apis/views-in-compose)

**Evidência e limite.** O relatório do aplicativo mostra os caminhos principais elegíveis a skipping, inclusive com argumentos instáveis. O rascunho ainda muda de identidade numa edição, e um estado lido no próprio escopo o invalida. Contagens de compilação não medem trabalho por frame. A alternativa A usa fronteiras estreitas e evita anotações globais. B usa identidade e geometria de itens como projeção. C aproveita a interoperabilidade já existente no SDK e testa o custo da ponte.

## Now in Android · Estado por funcionalidade

**Revisão e licença.** Commit `b9a80fc038e8dd1e2dc08fff4ff9feb40d6f3ef3`, que migra rotas para NavKeys. A tela e o ViewModel foram conferidos nesse commit. Apache-2.0. [Histórico do arquivo](https://github.com/android/nowinandroid/commits/main/feature/foryou/impl/src/main/kotlin/com/google/samples/apps/nowinandroid/feature/foryou/impl/ForYouScreen.kt) · [Licença](https://github.com/android/nowinandroid/blob/main/LICENSE)

**Problema e técnica.** O feed precisa combinar onboarding, resultados de dados e sincronização com donos claros sem fazer do scaffold o consumidor de todos os fluxos. `ForYouViewModel` expõe fluxos por intenção, incluindo feed e onboarding com `WhileSubscribed`. A rota coleta com lifecycle e passa parâmetros e eventos à apresentação. A grade preguiçosa tem tracker de jank, e `ReportDrawnWhen` marca prontidão de startup segundo o estado que o app espera. [Código da tela](https://raw.githubusercontent.com/android/nowinandroid/b9a80fc038e8dd1e2dc08fff4ff9feb40d6f3ef3/feature/foryou/impl/src/main/kotlin/com/google/samples/apps/nowinandroid/feature/foryou/impl/ForYouScreen.kt) · [Código do ViewModel](https://raw.githubusercontent.com/android/nowinandroid/b9a80fc038e8dd1e2dc08fff4ff9feb40d6f3ef3/feature/foryou/impl/src/main/kotlin/com/google/samples/apps/nowinandroid/feature/foryou/impl/ForYouViewModel.kt)

**Evidência, limite e aplicação.** O código demonstra fronteiras e política de assinatura. A rota ainda coleta múltiplos fluxos no mesmo escopo e o exemplo não demonstra ganho isolado de separar cada coletor. O feed tem carga distinta de edição, e `ReportDrawnWhen` não comprova o primeiro pixel útil. A1 pode adotar fronteiras de consumo sem copiar a modularização, dependências ou modelo de sincronização. O lifecycle de coleta não deve parar recuperação e persistência de rascunho.

## Markor · Altura do campo e remedição

**Versão e licença.** Markor `v2026.10.0`, com a correção da PR `#2769` registrada desde a série 2.16. A PR bissecou a regressão até `64ff85b6`. O commit `f3c2659` é uma revisão do ajuste incluída na discussão. O código principal do app usa Apache-2.0. [Release](https://github.com/gsantner/markor/releases/tag/v2026.10.0) · [Changelog](https://github.com/gsantner/markor/blob/master/CHANGELOG.md) · [Licença](https://github.com/gsantner/markor/blob/v2026.10.0/LICENSE.txt)

**Problema e técnica.** A abertura de arquivos grandes e o foco ficaram mais lentos após um ajuste de layout. O mantenedor relata pressão de layouts repetidos por atualização de altura mínima, e a correção concentrou a sincronização da altura na inicialização e nos eventos necessários. O fragmento separa o campo de fonte com realce e a prévia, implementada em WebView. [Bisseção, código e testes descritos na PR](https://github.com/gsantner/markor/pull/2769) · [Fragmento de edição/visão](https://github.com/gsantner/markor/blob/master/app/src/main/java/net/gsantner/markor/activity/DocumentEditAndViewFragment.java)

**Evidência, limite e aplicação.** A bisseção é evidência para o próprio Markor. O caso não estabelece que `onTextLayout` ou o tamanho da viewport sejam a origem do custo do Vibrancy. O modo fonte e o modo visual de Markor fazem trabalhos diferentes da edição híbrida. A2 deve contar passagens antes de remover realimentação de layout. C pode usar um campo nativo como controle para reflow. O projeto mantém a restrição de apresentação sem WebView.

## AOSP DynamicLayout · Reflow nativo por região

**Revisão e licença.** `frameworks/base` em `6a61268`, arquivo `DynamicLayout.java` de blob `fc65f63f27b27d4e8d4cb8a5ce6f79d7e0289acb`, sob Apache-2.0. É um recorte do AOSP, separado da versão da biblioteca Samsung instalada no Galaxy. [Código e licença no cabeçalho](https://android.googlesource.com/platform/frameworks/base/%2B/6a61268/core/java/android/text/DynamicLayout.java) · [DynamicLayout na API](https://developer.android.com/reference/android/text/DynamicLayout)

**Problema e técnica.** Manter geometria e offsets coerentes após alterações locais. O código expande o intervalo até limites de parágrafo e spans que precisam quebrar juntos, usa `StaticLayout` para a região afetada e atualiza linhas, blocos e deslocamentos seguintes. Na inicialização ainda há geração para o texto inteiro. Seu uso dependerá do widget e de como o texto e spans são atualizados.

**Evidência, limite e aplicação.** A implementação fundamenta o controle C com `Editable`, foco e entrada nativos e atualização por intervalo. Não demonstra a latência de `EditText` no A06 nem assegura um caminho incremental se a ponte reaplicar a string ou os spans completos. Usar o widget público, medir a primeira abertura e comparar digitação ao longo do corpo. Uma linha única extensa pode continuar exigindo trabalho proporcional ao parágrafo.

## Sora Editor · Campo Android especializado

**Versão e licença.** Release `0.24.0`, commit exibido `43d9e73`. O projeto declara LGPL 2.1 ou posterior para a biblioteca principal. [Release e histórico dos componentes](https://github.com/Rosemoe/sora-editor/releases) · [Repositório e licença](https://github.com/Rosemoe/sora-editor)

**Problema e técnica.** Um editor View concentra texto, apresentação das linhas, seleção, viewport e teclado numa sessão própria. O `EditorRenderer.drawRows` percorre da primeira à última linha visual e mantém nós de renderização conforme esse recorte. Esse limite demonstra o alcance do desenho. A preparação do mapa de linhas pode abranger mais texto. A versão refatora renderização de linhas, modifica quebra visual e registra realce incremental. A documentação orienta limitar as dimensões dadas pelo host e chamar `release()` ao desmontar. O changelog relata correções de inserção em arquivo grande, interação sobre bidi, layout reutilizado e cache em rolagem. [Renderizador da versão](https://raw.githubusercontent.com/Rosemoe/sora-editor/0.24.0/editor/src/main/java/io/github/rosemoe/sora/widget/EditorRenderer.java) · [Guia de integração](https://github.com/project-sora/sora-editor-docs/blob/main/docs/guide/getting-started.md)

**Evidência, limite e aplicação.** O changelog documenta mudanças e correções no projeto, sem uma matriz física equivalente. É editor de código e realce, com expectativas distintas de esconder delimitadores, exibir tarefas/anexos e operar em TalkBack. É precedente para o segundo braço de C se o widget público não bastar. A comparação inicial do Vibrancy deve usar controle nativo próprio. A biblioteca e seus módulos não são dependências aprovadas.

## CodeMirror e Lezer · Janela visual e análise incremental

**Versão e licença.** `@codemirror/view` 6.43.4, `@codemirror/state` 6.7.0 e `@lezer/common` 1.5.2 como recortes identificáveis dos changelogs. Os módulos de referência usam MIT. [Changelog CodeMirror](https://www.codemirror.net/docs/changelog/) · [Changelog Lezer](https://github.com/lezer-parser/common/blob/main/CHANGELOG.md) · [Licença CodeMirror View](https://github.com/codemirror/view/blob/main/LICENSE) · [Licença Lezer](https://github.com/lezer-parser/common/blob/main/LICENSE)

**Problema e técnica.** O editor conserva o documento e a seleção numa representação lógica. A vista calcula a parte real exibida, materializa o conteúdo e uma margem e mantém estimativas de alturas fora da janela. Transações permitem remapear intervalos e âncoras. Lezer reutiliza fragmentos de árvore de regiões não alteradas, considerando o contexto e as mudanças de posição. Um recorte de tela e um recorte sintático podem ter limites diferentes. [Guia de estado e viewport](https://codemirror.net/docs/guide/) · [API de intervalos e seleção](https://codemirror.net/docs/ref/) · [Análise incremental no Lezer](https://lezer.codemirror.net/docs/guide/)

**Evidência, limite e aplicação.** A documentação descreve a separação e o changelog mostra problemas reais de composição de teclado e decoração em fronteiras. A virtualização no DOM e a política de IME do navegador não se transferem diretamente a Compose nem comprovam vantagem no A06. É referência conceitual para B, em particular para mapa de alturas, alvo lógico do cursor e invalidar a partir de um intervalo. Os invariantes do Vibrancy pedem integração Kotlin/Android nativa e a semântica Markdown atual.

## Consequências para a prova

| Técnica examinada | Prova no Vibrancy | Pergunta que decide |
| --- | --- | --- |
| Consumo por funcionalidade e menor coleta de estado | A1, mantendo uma publicação coerente para rota e revisão | O primeiro cartão e a rolagem melhoram quando mudanças sem relevância deixam de propagar? |
| Impedir remedição acidental de altura e troca de estado entre fases | A2, um fator por variante | O campo mede menos vezes durante toque, foco, IME e entrada sem alterar geometria visível? |
| Separar documento, viewport e parse | B, com seleção lógica e materialização em janelas | A medição segue o visível e o input continua correto ao atravessar partições? |
| Reflow nativo e ciclo explícito de vida | C, primeiro controle com widget Android do SDK | A primeira medida e o resíduo de memória diminuem sem custo de ponte, regressão visual ou perda de entrada? |

A arquitetura atual permanece como controle. As provas A, B e C usam a mesma persistência e são comparadas em condições equivalentes antes de qualquer escolha.

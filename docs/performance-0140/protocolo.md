# Vibrancy — Protocolo de engenharia de performance 0.14.0

> Registro histórico do ciclo 0.13.9.b.N: os formatos e comandos atuais estão em [VERSOES.md](../../VERSOES.md).

## Objetivo

Transformar o Vibrancy em um editor Markdown Android de primeira prateleira em desempenho, responsividade, eficiência de recursos, escalabilidade e integridade.

O projeto está na sequência de builds 0.13.9.b.N. A versão 0.14.0 estável representa o marco de validação deste ciclo.

Projeto: `/var/home/vni/Dev/Projetos/Vibrancy`

Stack atual: Kotlin, Jetpack Compose e Material 3.

## 1. Princípios fundamentais

- Performance é um requisito central do produto.
- Organização arquitetural não justifica desperdício de recursos.
- A ausência de ganhos em otimizações anteriores não comprova que a arquitetura atingiu seu potencial.
- Priorize eliminar trabalho desnecessário antes de acelerar ou armazenar seus resultados.
- Toda mudança deve ser fundamentada em evidências.
- Não confunda microbenchmarks favoráveis com melhoria na experiência completa.
- Não preserve uma implementação ineficiente apenas por ela fazer parte da arquitetura atual.

## 2. Invariantes permanentes

Preserve:

- Os arquivos Markdown como única fonte de verdade.
- SQLite exclusivamente como índice derivado e reconstruível.
- Funcionamento local-first e offline.
- Kotlin como linguagem principal.
- Integridade, portabilidade e legibilidade dos arquivos.
- Persistência atômica, UUIDs e revisões.
- Semântica Markdown e funcionalidades existentes.
- Identidade visual, acessibilidade e comportamento funcional.
- Ausência de WebView e serviços externos obrigatórios.

Jetpack Compose permanece a tecnologia preferencial de apresentação.

Entretanto, organização dos estados, navegação interna, componentes, layout, virtualização, renderização, divisão de seções e implementação dos campos de texto não são invariantes.

É permitido questionar essas estruturas e experimentar alternativas isoladas, inclusive interoperabilidade com Android Views nativas quando houver justificativa. Uma substituição tecnológica ampla exige decisão específica do responsável pelo projeto.

## 3. Referências anteriores

Consulte:

- `docs/desempenho-fisico-0.13.9.b.2.md`
- `docs/desempenho-etapa-01-recentes.md`
- `docs/desempenho-etapa-02-home.md`
- `docs/desempenho-etapa-03-editor.md`
- `docs/desempenho-consolidado.md`

Não repita investigações já concluídas sem uma hipótese nova.

Resultados anteriores:

- Recentes: P95 de 14,00–14,39 ms na primeira referência próxima de release e 19,23–19,55 ms na validação integrada.
- Prefetch de 5 itens superior às alternativas de 0 e 2 nos cenários testados.
- Cache de prévias com 48 entradas.
- Home: aproximadamente 663–697 ms até o primeiro cartão com conteúdo.
- Primeira página: 22 ms em IO e 356 ms até publicação no cenário diagnosticado.
- Reconciliação: 190 ms com 200 notas e 552 ms com 1.000.
- Editor com 200 notas: commit mediano de 171,2 ms a frio e 105,3 ms a quente para nota curta.
- Nota de 100 parágrafos: commit mediano de 259,1 ms a frio e 151,8 ms a quente.
- Compilação de shaders de 154,3 ms observada no piloto.
- Travessia de quadro longo contendo 218 ms de medição, incluindo subcomposição.
- Cache de spans Markdown sem benefício suficientemente consistente.
- Uma janela exploratória de edição no início de nota longa apresentou mediana de 112,8 ms por quadro.
- 95 testes locais aprovados na validação integrada.
- Nenhuma candidata das três etapas anteriores foi integrada ao código de produção.
- Referências próximas de release utilizaram ART em speed.
- Baseline Profiles existentes continham regras de bibliotecas, sem regras identificadas no namespace do aplicativo.

Esses valores pertencem a protocolos e amostras diferentes. Não combine durações aninhadas nem trate comparações incompatíveis como ganhos comprovados.

## 4. Protocolo experimental

Utilize builds release, não debuggable e profileable quando necessário.

Separe:

- Diagnóstico instrumentado.
- Medição de desempenho com instrumentação mínima.
- Instalação normal representativa do usuário.
- Compilação ART controlada para diagnóstico.
- Compilação parcial com Baseline Profiles.
- Compilação completa como referência diagnóstica.

Controle temperatura, alimentação, escala de fonte, densidade, animações, taxa de atualização, estado do processo, biblioteca, caches e gestos.

Utilize Perfetto, FrameTimeline, Macrobenchmark quando viável, Trace Processor, gfxinfo e ferramentas existentes.

Diferencie:

- Estado publicado.
- Composição iniciada.
- Layout produzido.
- Conteúdo desenhado.
- Quadro submetido.
- Quadro efetivamente apresentado.
- Disponibilidade real para interação.

Quando o quadro marcado for descartado, tente correlacionar o primeiro quadro posterior que efetivamente apresente o conteúdo. Registre falhas de correlação e cobertura das amostras.

Não utilize placeholders, callbacks internos ou árvores de acessibilidade como substitutos automáticos da experiência visual.

Para triagem, utilize pelo menos três rodadas independentes por condição. Para decisões arquiteturais, priorize dez ou mais rodadas pareadas quando viável, alternando a ordem das variantes.

Registre medianas, dispersão, amostras individuais e quantidade de observações. Não estime percentis de abertura com amostras insuficientes.

## 5. Segurança operacional

Consulte `/var/home/vni/Dev/AGENTS.md` e as instruções do projeto.

Preserve alterações locais, ambiente de desenvolvimento, SDKs, ferramentas e configurações globais.

Utilize cópias isoladas que representem corretamente o checkout, inclusive modificações preexistentes.

Dispositivo autorizado: Galaxy A06 `R9XX901CBAM`.

Pacote sintético autorizado: `com.vibrancy.perf.audit`.

Aplicativo real protegido: `com.local.notedesk.android`.

Não consulte notas pessoais, limpe dados reais, sobrescreva o aplicativo real, altere configurações globais ou instale outros pacotes sem autorização específica.

Não utilize root, manipulação de frequências ou desativação de proteções do dispositivo.

Ao terminar cada sessão, remova exclusivamente os artefatos temporários do dispositivo criados pelo ensaio. Preserve relatórios, scripts, hashes e resultados necessários para reprodução no computador.

## 6. Organização das entregas

Utilize `docs/performance-0140/` para os novos relatórios.

Cada etapa deve registrar:

- Referência de código e build.
- Hipóteses investigadas.
- Evidências.
- Experimentos executados.
- Resultados comparáveis.
- Decisões tomadas.
- Limitações.
- Riscos.
- Estado do Git.
- Resumo compacto para a próxima etapa.

Não realize commits, pushes, publicação, assinatura definitiva ou alterações automáticas de versão sem autorização.

As etapas 4, 5 e 6 não autorizam mudanças no código de produção.

As etapas 7 e 8 autorizam somente integração controlada de soluções validadas.

A etapa 9 não autoriza publicar automaticamente a versão 0.14.0.

Não considere uma etapa fracassada por rejeitar uma hipótese. Entretanto, o objetivo deste ciclo é encontrar melhorias reais, não simplesmente produzir novos relatórios.
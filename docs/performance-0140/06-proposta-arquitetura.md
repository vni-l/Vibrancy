# Proposta de decisão · Apresentação do editor Vibrancy

11 de dezembro de 2026 · decisão proposta para avaliação · [Laboratório e evidências](06-laboratorio-arquitetural.md) · [Auditoria](05-auditoria-arquitetural.md)

A revisão do checkout, as evidências das Etapas 1 a 6 e as unidades condicionais estão na [preparação da Etapa 7](07-integracao-arquitetural.md). A decisão de integração segue pendente.

## Decisão proposta

Manter a arquitetura atual como controle e como caminho de produção até que uma prova preserve integralmente a edição. O próximo experimento de maior potencial é uma **sessão lógica única com materialização por regiões**, comparada ao campo nativo apenas nas jornadas de mesma formatação e interação. A sessão deve possuir seleção e composição globais em offsets UTF-16. O índice de blocos e a geometria pertencem à apresentação e podem ser descartados e reconstruídos. O Markdown continua sendo o único documento persistido.

A decisão de integrar mudanças no editor fica sujeita a resultados equivalentes e verificação de integridade. A fronteira estreita da Home pode ser avaliada separadamente com o mesmo visual, catálogo, prefetch e conteúdo. Uma melhora na abertura de uma região do editor tem valor mesmo como diagnóstico, mas não basta se o cursor, teclado ou seleção falharem fora dela.

## Fundamentação

Com 10.000 caracteres, B reduziu o commit mediano de 290 para 143 ms, a apresentação de 323 para 181 ms e a medição de cerca de 137 para 45 ms. Com 100 parágrafos, o commit mediano ainda foi de 195 ms. A triagem de B tem ganho em duas formas de corpo contínuo e uma lacuna estrutural de seleção e IME entre campos. A teve ganho variável e piorou a rolagem rápida na Home com 200 notas. C reduziu o custo de medição com fonte visível e continua sendo um controle técnico até recuperar a experiência híbrida. Nenhum desses resultados aprova integração.

Nos pilotos de 1.000 e 5.000 notas com um documento de 100 mil caracteres, a apresentação caiu de cerca de 4,2 s para 172–173 ms, com uma rodada válida por condição. O PSS de B chegou a 634–660 MiB. A sessão única precisa provar um limite para a memória nativa, além de manter a vantagem de abertura e a integridade de edição.

## Integração incremental condicionada à validação

1. Definir uma operação de edição com UUID, versão do texto, intervalo original, texto de substituição, seleção e composição. Reaproveitar casos de histórico, checkpoints, conflito e salvamento. Garantir que editar durante IO não descarte caracteres nem avance a revisão de disco antes do commit.
2. Manter um único dono de foco e IME, com mapa canônico↔visível, seleção que cruza regiões e âncora independente do tamanho medido. Implementar primeiro um conjunto pequeno de operações e conferir os bytes produzidos contra o editor controle.
3. Materializar e medir uma janela de linhas ou blocos, com margem e estimativas corrigidas sem mover a âncora. Medir a linha única extensa como caso separado. Adicionar formatação, tarefas, vínculos, anexos e TalkBack antes de comparar uma candidata de integração.
4. Comparar em ordem alternada e em instalação normal, com ganho no primeiro conteúdo apresentado, na entrada real e em PSS. Correlacionar memória nativa antes da abertura, na edição, após retorno e após repouso. Validar alvo de 0.14.0 sem transferir a cauda para a Home. Usar ART `speed` apenas como diagnóstico em série separada.
5. Se os critérios forem cumpridos, integrar por trás de escolha de apresentação em build de teste, mantendo a renderização atual como controle. Habilitar gradualmente após paridade em notas curtas, contínuas e com blocos. Toda integração de produção pertence a uma etapa posterior.

## Reversão

Escolher o renderizador antes de abrir a nota e manter a escolha durante a sessão. Em regressão, retornar ao campo atual ao fechar e reabrir, preservando o checkpoint pendente. A apresentação nova e suas caches são transitórias. A reversão não migra arquivos, índice nem UUIDs. Problemas de offset, perda de revisão, falha de recuperação, regressão de acessibilidade ou aumento sustentado de memória suspendem a integração.

# Vibrancy 0.13.9-b.5 — Preview

Esta beta consolida o armazenamento em Markdown da b.4 e acrescenta ferramentas para identificar conflitos e recuperar operações interrompidas.

## Identidade e integridade

- O aplicativo identifica UUIDs duplicados durante o inventário e suspende associações ambíguas, preservando os arquivos envolvidos.
- Vínculos privados passam a ser conferidos contra a revisão registrada. Caminhos desocupados observados são protegidos contra reutilização indevida.
- A revisão assistida permite examinar candidatos, reconectar vínculos elegíveis após confirmação ou salvar uma cópia independente. Uma mudança externa do mesmo nome pode ser sugerida quando há evidências suficientes para revisão.
- A gravação e a movimentação conferem revisões. O diário de movimentação inclui notas sem links a ajustar, estrutura de pastas e arquivos auxiliares.

## Coleções, imagens e referências

- O ZIP continua compatível com o formato anterior. A restauração verifica arquivos existentes e interrompe a integração em conflitos divergentes. Após interrupção, a seleção do mesmo ZIP permite retomar.
- A exportação verifica o arquivo preparado e confere o conteúdo entregue pelo armazenamento. A estimativa de espaço considera os arquivos restantes.
- Imagens idênticas podem ser reutilizadas após comparação dos bytes. A descoberta de anexos consulta caminhos ainda não presentes no inventário. Pastas de anexos recebem proteção de indexação por galerias compatíveis.
- Movimentações ajustam definições Markdown simples e links locais reconhecidos, preservando regiões literais. A Biblioteca também melhora o alinhamento de subpastas e da área de arraste.

## Compatibilidade e desempenho

Os arquivos Markdown continuam sendo a fonte do conteúdo. Novas notas gerenciadas mantêm nomes UUID.md, e arquivos com nomes convencionais continuam suportados. O índice SQLite permanece derivado, com paginação, prévias e prefetch.

A atualização usa o pacote Android existente, versionCode 53 e certificado compatível com a b.4. O APK foi compilado com R8, redução de recursos e Baseline Profile.

Foram aprovados 114 testes unitários e o lint Beta terminou com zero erros e nove avisos. Ensaios sintéticos no Galaxy A06 cobriram recuperação, conflitos, imagens, índice e restauração. O APK foi instalado sobre a b.5 anterior e seu hash conferido. A interface de revisão ainda aguarda validação visual completa.

## Limitações

O ZIP atual recupera UUIDs canônicos únicos pelo nome. Identidades de arquivos com nomes livres podem depender de vínculos privados ausentes no backup. Definições Markdown complexas e wikilinks não são atualizados automaticamente. A reconexão não reescreve links antigos. Em duplicações de UUID, a separação dos originais pode exigir intervenção manual. Alterações externas sem evidência suficiente não podem ser identificadas com certeza.

A exportação portátil, a evolução do backup de identidades e o formato Vibrancy.me pertencem ao ciclo b.6.

**APK:** Vibrancy-0.13.9-b.5.apk
**SHA-256:** `3c5a3cb5d674b86443a3d96c1b867997d5ae49031e0bd9a6fe7622abd3d80a3a`

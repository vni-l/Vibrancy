# Espaços e portabilidade · b.6

## Atualização · 0.13.9-b.6-lab.5

A raiz selecionada é utilizada diretamente, inclusive sem marcador. Quando indisponível, um diálogo permite selecioná-la novamente. A galeria, sua lixeira e a migração foram retiradas. Nenhuma limpeza das pastas anteriores é executada. O editor mantém anexos relativos e as exportações ZIP. A leitura de pacotes anteriores continua disponível para criação de uma nova raiz. As seções seguintes documentam o histórico.

A Lab usa o provedor local e mantém `.vibrancy/space.json`. Adoção de raiz antiga é explícita. A árvore concedida limita a detecção de sobreposição. Subespaços com área de controle são excluídos. Falhas de listagem ou identidade devem interromper operações dependentes.

Novas notas recebem `Título.md`, com NFC, comparação sem caixa, limite de 240 bytes na base, sem extensão duplicada ou nomes de dispositivos. Cabeçalho, YAML e quebras de linha pertencem ao corpo. Nomes no padrão UUID continuam reservados ao leitor legado. Movimentos dependem das operações nativas SAF. O diário confere revisões e permite reprocessar reescritas. Conflitos exigem revisão. Não existe transação entre documentos.

Links diretos, definições simples, imagens relativas ou antigas em attachments, vínculos UUID e wikilinks simples são interpretados pelo planejador. Fragmentos e aliases ficam fora da substituição. Código, comentários e frontmatter reconhecidos são protegidos. Sintaxe complexa, escapes, alvos ausentes ou ambíguos podem bloquear operações na coleção inteira. O editor só transforma o subconjunto de cartões que reconhece. Uma alteração externa não dispara reparo automático.

A galeria enumera imagens do espaço e usa miniaturas sob demanda. A lixeira de uma raiz marcada fica em `.vibrancy/trash/images/<operação>`. item.json v1 registra operação, espaço, origem, tipo, tamanho, data e SHA-256. content.bin preserva os bytes. O marcador completed inicia a retenção após remover a origem. A restauração não exige SQLite. A exclusão definitiva exige ação explícita, confirmação privada do prazo de 15 dias e nova inspeção. Uma entrada incompleta ou sem prova local pode exigir intervenção manual. Não há coleta automática de órfãos.

O ZIP integral conserva pastas, Markdown e imagens. O individual reúne a nota e as imagens reconhecidas, com ajuste na cópia. O app relê o pacote antes de copiar e compara o hash do destino SAF. Limites atuais de 1 GiB por coleção, 8 MiB por nota e 16 MiB por imagem. A Lab lê os formatos anteriores e desativa a geração de .me na interface. Restaurar cria uma raiz distinta. Uma falha pode deixar uma pasta parcial inativa. Reimporte para outra pasta.

A migração assistida de UUID.md exige confirmação da procedência. O plano privado por destino guarda nomes e revisões para retomar em pasta marcada. A origem é relida antes de ativar a cópia. O procedimento não infere autoria de notas com nomes livres. Use somente dados sintéticos.

## Histórico · 0.13.9-b.6-lab.3

Especificação experimental, sujeita a revisão. A b.5 continua publicada. A Lab usa os mesmos Markdown e o mesmo armazenamento ativo.

## Vibrancy.me

Arquivo ZIP clássico, sem senha, nomes UTF-8, compressão DEFLATE pelo exportador. Pode ser aberto por um descompactador comum, inclusive após trocar a extensão para .zip. A extensão e os hashes não autenticam a origem. Confira a procedência antes de importar. O conteúdo fica legível a quem tiver acesso ao pacote.

Na raiz existe um arquivo regular chamado exatamente `vibrancy-space.tsv`. Os outros arquivos conservam seus bytes e caminhos relativos. Diretórios têm entrada terminada em barra. O inventário contempla as pastas, inclusive vazias, os Markdown e imagens reconhecidas da árvore selecionada. No armazenamento privado antigo entram notas canônicas e imagens referenciadas em attachments. Pastas lógicas privadas, datas originais, permissões, rascunhos, preferências, marcadores de galeria e índices não viajam.

### Esquema 1

Texto UTF-8 sem BOM. Uma linha por registro, LF final obrigatório na saída, campos separados por uma tabulação literal, sem aspas ou escapes. A primeira linha tem quatro campos. As demais podem aparecer em qualquer ordem. Os nomes entre sinais de menor e maior indicam campos variáveis.

```text
vibrancy-space	1	<versão do app>	<quantidade de registros seguintes>
D	<caminho>
N	<caminho>	<sha256>	<origem>	<uuid>
I	<caminho>	<sha256>
```

- A versão do app contém de 1 a 80 letras ASCII, dígitos, pontos ou hífens. Contagem decimal sem zeros à esquerda. O próprio manifesto fica fora da contagem e dos hashes.
- D representa cada pasta, inclusive pais implícitos, sem barra final. N representa cada .md em UTF-8 válido. I representa cada imagem com extensão jpg, jpeg, png, gif, webp, bmp, heic, heif ou avif. O tipo é determinado pelo caminho, sem validação do codec.
- SHA-256 dos bytes descompactados, 64 dígitos hexadecimais minúsculos. UUID em hexadecimal minúsculo 8-4-4-4-12, único entre as notas.
- Filename exige o mesmo UUID no nome canônico. Binding exige nome livre e representa vínculo confirmado pela revisão no momento da exportação. A restauração registra esse ID e a revisão no diário da gravação e nas preferências do destino. Path exige nome livre e descreve o ID local observado. O destino recalcula a identidade pelo escopo e caminho, sem transformar esse valor em vínculo permanente.
- O leitor recusa registros desconhecidos, ausentes, extras, repetidos, contraditórios ou com hash incorreto. Versão desconhecida exige leitor atualizado. Um manifesto presente e inválido impede a importação. A ausência permite apenas o fluxo de ZIP sem manifesto, com aviso explícito, mesmo se o nome terminar em .me. Remover o manifesto elimina as evidências de identidade livre. Um terceiro pode alterar arquivos e recalcular hashes.

### Limites e restauração

Até 20 mil entradas e até 20 mil caminhos de conteúdo incluindo pais implícitos. Até 1 GiB no ZIP e 1 GiB expandido, diretório central até 16 MiB, nota e manifesto até 8 MiB cada, imagem até 16 MiB. Limite de expansão por arquivo igual ao maior entre 1 MiB e 1.500 vezes o tamanho comprimido. Caminho até 4.096 bytes, componente até 255. Separador /, sem componentes vazios, em branco, . ou .., ponto ou espaço final, controles, barra invertida ou caracteres : * ? " < > |. Comparação NFC em minúsculas para colisões. Sem links simbólicos Unix. Cabeçalhos locais e centrais devem concordar em nome, método e flags. Conferência de tamanho e CRC dos arquivos. O ZIP antigo também aceita .nomedia de até 4 KiB diretamente em attachments e o ignora.

O seletor interno abre documentos de qualquer MIME para inspeção. O Android recebe application/octet-stream para .me e application/zip para .zip. O app pede um documento novo, exige tamanho inicial zero e mostra o nome retornado após reler e verificar a cópia. Provedores sem tamanho ou sem releitura podem falhar. A Lab não registra associação global nem abre pacotes diretamente. Não edite o pacote como pasta ativa.

O usuário confirma após inspeção. Em pasta ocupada, somente caminhos exatos com tipos e bytes idênticos podem ser reaproveitados. Conflitos de identidade bloqueiam a integração. Imagens precedem notas. Se houver interrupção, selecione o mesmo arquivo novamente. Arquivos anteriores permanecem e cada nova gravação usa o diário SAF. A estimativa de espaço no destino cobre apenas o volume primário. Para criar outra identidade, importe um Markdown individualmente. Não há clonagem em lote. Para compatibilidade, escolha ZIP antigo dentro de Exportar espaço Vibrancy. Não foi verificada leitura de .me por versões antigas.

## você-para-sempre.zip

ZIP sem manifesto, com as mesmas pastas e imagens. A ordem natural dos caminhos originais determina a alocação. O título é o cabeçalho inicial iniciado por `# ` conforme o editor. Sem cabeçalho, inclusive com YAML inicial, usa Sem título. O nome é normalizado em NFC, caracteres inválidos viram sublinhado, extensões .md repetidas e pontuação terminal são retiradas. Dispositivos reservados recebem prefixo _. A base usa até 240 bytes UTF-8, sem partir pares substitutos. Colisões com pastas, imagens e notas na mesma pasta recebem (2), (3) e assim por diante. A grafia interna não muda.

O planejamento registra referências por origem e destino antes da gravação. Reconhece links e imagens inline simples, definições simples, fragmentos e wikilinks inequívocos por caminho ou nome único. Reescreve apenas o intervalo do destino. Segmentos Markdown usam escape percentual UTF-8. Preserva aliases e fragmentos. Reconhece o atalho histórico de imagem attachments na raiz e o vínculo canônico do editor. Até 100 mil correspondências. Na Lab.2, uma ausência ou ambiguidade detectada reserva a base do arquivo em todas as pastas, fixa homônimos e impede novas associações pelo mesmo nome. A referência fica literal. Nos casos de sintaxe inconclusiva detectada, como título opcional, parênteses ou cercas em citação, a árvore inteira conserva os nomes e os textos porque o destino potencial pode estar em qualquer pasta. O diálogo exige confirmação e mostra totais e até três exemplos locais. Antes de compactar, uma segunda resolução em memória compara os destinos dos links reconhecidos com os caminhos planejados para as mesmas origens. Divergência bloqueia. Sintaxes fora da detecção ainda podem perder vínculos.

### Parcialidade e integração na Lab.3

O .me completo mantém o esquema 1. Para uma cópia parcial a Lab.3 escreve o esquema 2, com os mesmos registros e um quinto campo positivo no cabeçalho. O leitor estrito do esquema 1 recusaria um campo adicional. A nova versão deixa explícita a exigência de leitor atualizado para essas cópias.

```text
vibrancy-space	2	<versão do app>	<registros>	<destinos indisponíveis distintos>
```

A contagem agrupa caminhos relativos resolvíveis ou, na ausência de caminho seguro, diretório e texto da referência. Não mede quantos arquivos físicos faltam. O leitor aceita também a indicação histórica `-partial-N` no produtor do esquema 1. A inspeção distingue essa indicação da contagem atual de ocorrências inline indisponíveis, incluindo referências externas. Não há autenticação de procedência. Os dois ZIP sem manifesto não registram a parcialidade histórica. O leitor recalcula as ocorrências reconhecidas mesmo em notas já presentes.

No SAF, a integração compara a prioridade relativa e a alternativa histórica attachments na raiz, nas duas direções. Um destino novo ou diferente bloqueia a união mesmo se os nomes coincidirem. Escolha uma pasta vazia. A conferência de hashes e a releitura final não tornam o provedor transacional.

Para recuperar uma referência ausente ou fora do espaço no editor SAF, aguarde o salvamento e use **Localizar imagem original**. Selecione o original conhecido. O aplicativo procura uma cópia no espaço por tamanho e SHA-256 e pede confirmação para as ocorrências iguais no corpo dessa nota. A procedência do original depende da escolha do usuário. Sem prova suficiente, conserve o texto.

Para nomes Unicode, preferir Python zipfile ou 7-Zip verificados no Linux. Info-ZIP 6.00 local alterou nomes com C.utf8 e pt_BR.utf8. Confira nomes e links após extrair. Não há garantia para Markdown arbitrário, HTML, extensões de plugins ou interpretação de wikilinks por outros editores.

O gerador compara revisões nas duas leituras, valida o ZIP temporário com o próprio leitor e confere o inventário final. A leitura é sequencial por arquivo. A memória inclui mapas, intervalos, buffers, o documento em processamento e o manifesto. Não existe snapshot atômico contra alterações externas. O destino só é solicitado depois da preparação. Uma falha do provedor durante a cópia final pode deixar documento incompleto.

## Fundação local em preparação

Etapa 1 de 5 da reformulação experimental para a Lab.4. A descrição anterior registra a Lab.3 instalada. Os formatos ZIP e .me e os nomes UUID das novas imagens continuam os da Lab.3.

```text
Meu espaço/
├── .vibrancy/space.json
├── attachments/
├── 24cbd266-8e42-4074-9237-32b9394f5bc5.md
└── Trabalho/Projetos/livre.md
```

O comando de criar pasta gera o marcador e o diretório de anexos na nova subpasta. A pasta existente sem marcador continua legada. Abra Armazenamento, use **Verificar pasta sem marcador** e confira a raiz antes de escolher **Adotar esta pasta como espaço**. Só a confirmação cria a identidade. O app não renomeia arquivos antigos. A adoção não exige criar anexos vazios. A primeira gravação em uma raiz de anexos ausente exige uma auditoria. Marcadores de galeria seguem a regra anterior.

```json
{"format":1,"spaceId":"6bc9e632-a7ce-4be7-897f-d93f977e6d80","attachments":"attachments"}
```

Perfil JSON UTF-8 de até 4.096 bytes, sem BOM. Apenas estas três chaves ASCII, sem escapes ou repetições, em qualquer ordem, com espaços JSON opcionais. Versão inteira 1, UUID canônico minúsculo não nulo, pasta literal `attachments`. Não há referência ao aparelho, título, URI, lista de notas ou estado de sincronização. O app não exige o marcador para ler o Markdown em outro editor.

O marcador é preparado em `.vibrancy-<uuid>.tmp/space.json`. Há releitura dos bytes, nova conferência da ausência do controle, renomeação da pasta e releitura do marcador publicado. Uma interrupção pode deixar uma pasta temporária reservada, excluída do catálogo e preservada para inspeção. Não apague uma pasta de controle desconhecida. Uma versão futura exige um leitor compatível. Marcador inválido, pasta de controle desconhecida, permissão perdida ou marcador conhecido que deixou de ser visível bloqueiam a ativação normal. Um documento acessível por consulta direta mas omitido da listagem indica ocultação. Se o provedor ocultar também a consulta direta, uma pasta ainda desconhecida pode parecer legada. O SAF não oferece publicação atômica global contra escritores externos.

| Operação | Identidade lógica | Instância local, documentos e estado |
| --- | --- | --- |
| Reabrir | Preserva o UUID confirmado | Mesmo provedor e ID da base efetiva recuperam o escopo, mesmo se a concessão anterior cobria o pai. Mudança de marcador suspende a sessão até nova seleção. |
| Trocar de pasta | Usa a identidade do destino ou o modo legado | Não copia arquivos. Aplica o escopo do destino a índice, rascunho, diários, vínculos, fixação, prévias e transferências pendentes. |
| Adotar | Gera UUID após nova auditoria | A associação local registrada na adoção conserva o escopo legado e as identidades privadas dos nomes livres. |
| Duplicar a árvore | A cópia byte a byte conserva o UUID lógico | Outra localização recebe outro escopo, mesmo com os mesmos UUIDs de notas. Duplicação independente com regeneração explícita do marcador não é oferecida nesta etapa. |
| Restaurar | Uma cópia física integral com marcador conserva o UUID. Os formatos atuais não transportam o marcador. | A restauração por ZIP ou .me mantém a raiz escolhida, inclusive se legada. Arquivos canônicos e vínculos comprovados seguem as regras de cada formato. |
| Integrar | Preserva a identidade do destino | A união não importa preferências, rascunhos nem diários. Valem as verificações de conflito da Lab.3. |

A chave da localização conserva a derivação anterior de autoridade e ID do documento. Para raízes marcadas, o escopo combina essa chave e o UUID lógico, exceto na adoção local que mantém continuidade. A substituição externa por uma réplica com o mesmo ID no mesmo endereço pode ser indistinguível de uma reabertura. Mudanças externas entre consultas permanecem sujeitas à conferência de revisões e às limitações do provedor.

Uma subárvore que apresente `.vibrancy`, mesmo inválida, é uma fronteira. Não é listada, movida com um ancestral ou incorporada aos pacotes. O ZIP não pode introduzir diretórios de controle. A detecção de áreas omitidas usa o formato de ID do provedor local Android. Nenhuma operação de busca tenta subir acima da base. Uma concessão limitada a uma filha pode ocultar qualquer ancestral. Uma referência reconhecida que ultrapasse o limite gera um aviso do espaço e bloqueia a adoção e a criação automática de uma raiz concorrente. Não há seleção por foto para a saída da raiz. A recuperação assistida da Lab.3 permanece para ausências internas. Extensões Markdown não reconhecidas e uma filha sem qualquer sinal de recorte não permitem inferir a raiz original.

### Fundação consumida pela Etapa 2

O motor usa a sessão validada, `spaceId` opcional, `scope` local, inventário filtrado e caminhos relativos à base efetiva. O UUID lógico isolado não concede acesso. A Etapa 2 incorporou endereçamento por conteúdo e ocorrências. O catálogo de dependências e o transporte recuperável continuam pendentes.

## Anexos por conteúdo na Etapa 2

Nos espaços SAF, o seletor lê até 16 MiB em IO, verifica o contêiner e pede uma decodificação reduzida ao Android. O nome de origem é irrelevante. A extensão sai dos bytes (jpg, png, gif, webp, bmp, heic, heif ou avif, conforme contêiner e suporte do dispositivo). O perfil é conservador, inclusive quanto ao fim de JPEG e às marcas principais ISO BMFF. A validação estrutural não equivale à decodificação completa de todos os quadros. Um formato não reconhecido ou incompleto deve ser reapresentado em formato válido. Nunca recodificar para caber no limite.

O endereço é `attachments/<sha256>.<ext>`, com SHA-256 dos bytes originais em 64 dígitos hexadecimais minúsculos. A ocorrência contém o caminho relativo ao diretório físico atual da nota. A chave UUID de um cartão serve somente à interface. Sob um bloqueio de publicação por processo, o motor SAF existente confere o destino, compara os bytes integrais para reuso ou usa a gravação verificada. Um endereço ocupado com outros bytes bloqueia a operação e mantém o arquivo e a origem do seletor intactos. Uma edição da fotografia gera outro hash ao reinserir. Não há garantia de exclusão mútua com outro processo SAF.

Uma mudança externa que preserve tamanho e data é detectada na releitura gerenciada. O cache visual em memória só é reutilizado após a conferência. Um cartão já exibido não monitora o provedor em tempo real. A leitura de imagem gerenciada conserva os bytes verificados para decodificar a mesma versão. A ampliação informa falha se a releitura falhar. ZIP e .me validam o endereço durante a passagem de hash já necessária. Ausências continuam marcadas como parciais, mesmo havendo candidato sem reescrita. Uma divergência canônica interrompe o transporte.

Arquivos livres, UUIDs e subpastas legadas permanecem onde estão. Vale o caminho exato e, apenas para a convenção histórica explícita attachments/nome em subpasta, a alternativa da raiz se o relativo estiver ausente. A primeira inserção de bytes já existentes apenas em nomes livres custa uma cópia adicional do tamanho original por conteúdo distinto. Isso evita calcular hashes de toda a árvore na inserção. Não se excluem anexos SAF por remoção de cartão, nota ou aparente desuso. O armazenamento privado anterior à escolha de espaço conserva seu fluxo legado.

### Ocorrências e provas

`references` em PortableLinks interpreta destinos inline, fragmentos, títulos simples e definições explícitas únicas de uma linha. `imageUses` distingue o intervalo UTF-16 inclusivo da ocorrência do intervalo substituível do destino, que pode ser compartilhado por uma definição. O texto integral permite recuperar a expressão literal, inclusive fragmento e título. Um caminho percentual é decodificado uma vez. YAML inicial, cercas simples, código inline, escapes e comentários reconhecidos são preservados. HTML geral, sintaxe aninhada, extensões, títulos complexos, queries e definições multilinha não têm interpretação completa. Wikilinks simples são tratados apenas na projeção portátil, sem busca de imagens por basename. O editor e Recentes projetam apenas o subconjunto de cartões locais. Os consumidores deixam o texto de formas duvidosas intacto. O núcleo não é um parser CommonMark completo.

A raiz autorizada limita toda abertura. Uma referência gerenciada válida e ausente permite verificar cópias no inventário local pelo hash esperado. No caso de saída da raiz, somente se identifica candidato interno por prova, sem abrir o destino externo. A busca excepcional pode ler o inventário inteiro. A leitura direta não o percorre. Um arquivo presente divergente bloqueia associação. Para legados ausentes, conservar o texto e o diagnóstico. O seletor manual exige original indicado, nota salva com mesma revisão, referência e contagem, conferência dos bytes e confirmação do usuário. O botão permanece. Não há reparo em massa nem reescrita durante abertura.

### Contrato para o catálogo da Etapa 3

Indexar por escopo físico validado, identidade da nota e revisão dos bytes. Registrar intervalo da ocorrência e do destino, literal, tipo, caminho autorizado ou diagnóstico, hash esperado e procedência (endereço gerenciado, prova da revisão ou original confirmado). Associar a observação do arquivo físico separadamente do recurso esperado. Invalidar prova legada ao mudar revisão, intervalo, destino ou escopo. Revalidar autorização e bytes do candidato antes de confiar em qualquer observação. Tamanho e data são pistas de custo. Diferenciar ausente, externo, saída da raiz, inválido, não suportado, divergente, autorização perdida e erro de decodificação. Regerar prévias derivadas com o novo interpretador. Compartilhar candidatos por hash no catálogo futuro. O Markdown e os arquivos são suficientes para leitura externa. Nenhuma tabela foi criada nesta etapa.

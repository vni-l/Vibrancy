# Vibrancy 0.13.9-b.4 — Preview

Esta atualização reúne melhorias no gerenciamento de arquivos, pastas e páginas. A coleção pode ficar em uma pasta escolhida no aparelho, com notas em Markdown e imagens acessíveis fora do aplicativo. Esta é uma prévia beta. A 0.13.8 continua como release principal.

## Arquivos e coleção

- Escolha uma pasta para a coleção ao configurar o espaço ou em **Ajustes → Armazenamento**. A migração dos arquivos privados é oferecida explicitamente, com conferência e tratamento de conflitos. Trocar de pasta não move a coleção automaticamente.
- Importe e exporte coleções ZIP preservando a hierarquia, os arquivos Markdown e as imagens reconhecidas. A restauração apresenta um resumo, permite cancelar e informa conflitos e referências de imagens ausentes. Para evitar colisões, prefira restaurar em uma pasta vazia.
- Notas em subpastas reconhecem imagens por caminhos relativos e também anexos da pasta `attachments` na raiz quando necessário. Mover uma nota ajusta os caminhos pertinentes. O salvamento verifica alterações externas e oferece recuperação em caso de conflito.
- A pasta escolhida contém os arquivos da coleção. Perfil, preferências, rascunho e fixação permanecem no armazenamento privado e não integram o ZIP. A limpeza de imagens na coleção compartilhada é manual.

## Pastas e páginas

- A Biblioteca apresenta a árvore de pastas e subpastas no contexto, com expansão independente, animações de abertura e fechamento e recuo limitado a partir da terceira subpasta. As pastas técnicas `attachments` ficam ocultas na navegação.
- Arraste notas e pastas para organizá-las, revele subpastas durante o arraste e use **Sem pasta** para devolver uma nota à raiz. Os menus mostram prévias de notas e contagens de pastas.
- Personalize a cor dos ícones das pastas. A cor atual aparece contornada na cor de destaque do tema, e a escolha é aplicada ao fechar o menu. As cores ficam no aparelho e não são incluídas no ZIP.
- As prévias de notas no gerenciador seguem o visual de Recentes. A busca ganhou uma lupa, notas fixadas exibem um ícone de pin e os destaques, ajustes e alinhamentos foram refinados para os temas claro e escuro.

## Imagens e desempenho

As imagens anexadas reutilizam prévias em memória e em cache, com preparação de imagens próximas durante a leitura. As miniaturas de Recentes também compartilham esse trabalho. Os arquivos originais permanecem na coleção. A build mantém R8, redução de recursos e Baseline Profile da série de desempenho iniciada antes da b.4.

## Instalação

O APK usa `com.local.notedesk.android`, versão `0.13.9-b.4`, código Android 48 e requer Android 8.0 ou posterior. É uma beta otimizada, sem depuração, assinada com o certificado de desenvolvimento compatível com as betas anteriores. Atualizar exige o mesmo pacote e certificado e um código instalado inferior. Exporte uma cópia de suas notas e imagens antes de atualizar. Se o Android solicitar desinstalação, cancele para preservar os dados privados.

## Validação

O fluxo de imagens em ZIP foi exercitado na Lab.12 com uma coleção sintética isolada, incluindo notas em subpastas, imagens na raiz e referências ausentes. Foram verificadas a importação, a leitura, a rolagem, as prévias em Recentes e a integridade dos arquivos. O usuário confirmou o funcionamento nas rodadas seguintes. Essa verificação não abrange todos os arquivos, aparelhos ou provedores de armazenamento. A beta final parte da Lab.13 e inclui uma correção na observação do estado das imagens identificada pelo lint da distribuição.

A distribuição passou por 103 testes unitários, lint Beta com zero erros e oito avisos, e verificação dos metadados, assinatura, integridade, R8 e perfis. A instalação sobre a beta de código 47 no Galaxy A06 foi confirmada por ADB e o hash do APK instalado coincide com o arquivo distribuído. Os testes sintéticos de importação citados acima foram executados na Lab.12, e não repetidos na beta otimizada final.

O arquivo `Vibrancy-0.13.9-b.4.apk` tem 1.474.691 bytes e SHA-256 `e8f8cf2cc75a37ded1800bc299599dc49564fc886fb1c24c4394322fb2f62fed`.

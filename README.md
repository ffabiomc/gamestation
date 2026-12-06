# GameStation

Console retrô para Android TV, com catálogo preto estilo Netflix.

## Como rodar
1. Abra a pasta no Android Studio (Ladybug ou mais novo) e aguarde o Gradle sincronizar.
2. Rode no emulador de Android TV ou numa TV com depuração USB/Wi-Fi.
3. Copie seus jogos para `Android/data/com.gamestation.app/files/games/`.
   - Capas: `games/capas/Nome_do_jogo.png`
   - Descrições: `games/info/Nome_do_jogo.txt`

## Compilar no seu computador
Antes do primeiro build, rode `bash scripts/baixar_cores.sh` para baixar os cores de emulação.
(No GitHub Actions isso é feito automaticamente.)

## Imagem em telas atuais
- Padrão: o jogo ocupa a tela toda (esticado até as bordas) (proporção "Tela cheia") com pixels suavizados (nitidez "Suave"). Os dois podem ser trocados em Configurações.
- Nítido: ampliação com pixels mais definidos.
- Escala inteira: a altura da imagem vira múltiplo de 224 (altura original do jogo), centralizada, com barras pretas nas sobras. Ignora a proporção escolhida.
- Scanlines: linhas escuras desenhadas pelo app, uma por linha original do jogo, em 3 intensidades.

## Pasta dos jogos
Por padrão: `Android/data/com.gamestation.app/files/games/`. Em Configurações > Pasta dos jogos dá para escolher outra pasta (pendrive, Downloads...). Subpastas não são lidas, e capas/descrições continuam salvas na pasta do app.

## Já pronto
- Tela de catálogo com destaque no topo e fileiras por console
- Leitura da pasta de jogos, capas e descrições
- Navegação por controle remoto/gamepad (setas e botão A)
- Emulação de SNES (Snes9x) e Mega Drive (Genesis Plus GX) via LibretroDroid
- Controles USB/Bluetooth, até 2 jogadores
- Busca automática de capa e descrição (botão "Atualizar capas" no topo para repetir)
- Tela de abertura com logo animado e som de boot; sons ao navegar e confirmar
- Ícone adaptativo e novo banner para a tela inicial da Android TV
- Configurações: filtro de imagem (CRT/LCD), nitidez (suave, nítido, escala inteira), proporção (tela cheia, original, 4:3, 16:9), scanlines ajustáveis, sons, layout dos botões (estilo Nintendo) e escolha da pasta dos jogos
- Controles na tela (joystick e botões) para jogar no celular: opção em Configurações, desligada por padrão
- Menu de pausa (botão Voltar, Menu ou Home do controle): continuar, salvar, carregar, configurações, sair
- Configurações dentro do jogo: mudanças aplicadas na hora e volta à pausa de onde parou
- Salvamento automático ao sair e salvamento da bateria (SRAM)

## Próximos passos
1. Mapeamento livre de botões (hoje há só a troca estilo Nintendo)
2. Mais filtros de imagem e tela cheia com proporção ajustável

## Compilar pelo GitHub
A cada push, o GitHub Actions compila o app. Para baixar o APK:
Actions > última execução > Artifacts > GameStation-debug-apk.

## Licenças
O LibretroDroid é GPL-3.0 (o app inteiro passa a seguir essa licença) e os cores Snes9x e Genesis Plus GX têm licença não comercial. Uso pessoal, sem venda.

## Capas e descrições
- Capas: libretro-thumbnails (funciona quando o arquivo segue o padrão No-Intro, ex.: `Super Mario World (USA).sfc`) ou imagem da Wikipédia.
- Descrições: texto da Wikipédia (pt, depois en), licença CC BY-SA. Jogos obscuros podem não ser encontrados: aí é só colocar a capa/descrição à mão.

## PSP local e Abrir com

Copie arquivos ISO ou CSO para a pasta de jogos do GameStation ou selecione uma pasta no dispositivo ou pendrive. Os jogos de PSP aparecem em Meus jogos e na fileira PSP. Eles ficam fora do catálogo online. Pelo gerenciador de arquivos, selecione a ROM e procure GameStation no menu Abrir com. A disponibilidade desse menu depende do gerenciador.

A emulação usa o core PPSSPP e os arquivos de sistema distribuídos pelo Libretro. Use um gamepad para PSP. Arquivos acessados pelo seletor podem exigir espaço para uma cópia temporária. Os estados do PSP ficam em um diretório próprio.

## PlayStation local

Coloque os discos PS1 no formato CHD na pasta de jogos ou em uma pasta selecionada do dispositivo ou pendrive. Eles aparecem em Meus jogos e na fileira PlayStation. Quando o gerenciador de arquivos der essa opção, também é possível usar Abrir com → GameStation. Use um gamepad.

O core PCSX ReARMed usa BIOS emulada por padrão. Em Configurações → BIOS do PlayStation, é possível importar uma imagem própria reconhecida dos modelos SCPH-101, SCPH-1001, SCPH-5500, SCPH-5501, SCPH-5502 ou SCPH-7001. A BIOS original é fornecida pelo usuário. Consulte [a documentação do PCSX ReARMed](https://docs.libretro.com/library/pcsx_rearmed/) para detalhes. O Memory Card virtual e os estados de PS1 ficam em diretórios próprios. Esta versão de teste prioriza CHD de um disco.

Na versão 0.18, discos de PS1 em CUE + BIN também podem ser abertos. Mantenha o CUE e todas as faixas BIN referenciadas no mesmo diretório. Pelo seletor do Android, conceda acesso à pasta inteira em Adicionar jogos → Pasta ou importe o CUE junto das faixas. Selecione o CUE para iniciar. Imagens BIN avulsas com cabeçalho de CD recebem orientação para abrir pelo CUE ou CHD.

Em Adicionar jogos, selecione a plataforma antes de importar arquivos. Para PS1, selecione o CHD ou o CUE junto com todos os BIN. Um único BIN bruto com setores de CD de 2352 bytes pode ser importado como disco de faixa única. Quando houver mais faixas, use o CUE original. A opção Selecionar pasta continua disponível para coleções com vários consoles.

## Catálogo de SNES offline

Em Configurações → Baixar todo o catálogo, confirme para guardar os jogos e as capas disponíveis no dispositivo. O app preserva arquivos já baixados e retoma pelos que faltam. Capas indisponíveis continuam identificadas pelo título. A biblioteca é carregada do aparelho na inicialização.

Configurações → Verificar atualizações do catálogo consulta `https://fabiomenezes.com/snes/catalogo.json`. Publique o índice nesse endereço. O arquivo `app/src/main/assets/catalogo.json` serve de base inicial. O campo `jogos` contém objetos com `titulo` e `caminho_rom` relativo à pasta `snes`. Os campos `capa`, `descricao`, `genero` e `nomes_arte` são opcionais. Para adicionar títulos, atualize esse índice no servidor. Baixar novos jogos fica disponível depois da consulta e é uma ação separada. Esta opção não atualiza o aplicativo.

### Abrir o menu pelo joystick

Durante a partida, segure Start (Options em vários controles) ou Select por um segundo. Também é possível segurar L3 e R3 juntos. No menu, escolha Sair para o catálogo para voltar à biblioteca. Voltar no controle remoto continua disponível.

Em Configurações → Controles, pressione os botões para ver o nome do controle e os comandos recebidos. Use Atribuir Jogador 1 ou 2 para reservar a posição de cada controle, ou Atribuição automática para voltar à ordem de uso. Escolha o console antes de mapear botões ou definir o atalho de pausa. Os perfis são salvos por controle e console. A zona morta também pode ser ajustada nesse menu.

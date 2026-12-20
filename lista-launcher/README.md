# Lista — launcher minimalista para Android

Tela inicial em forma de lista: o relógio, a data e os apps que você escolher, com ícones pequenos
(coloridos, discretos em preto e branco ou sem ícones, nas opções).

**APK pronto:** [`apk/Lista-Launcher-1.8.apk`](apk/Lista-Launcher-1.8.apk) (~140 KB, Android 8.0 ou mais novo)

| Tela inicial | Biblioteca (Blocos) | Categoria aberta | Lista |
|---|---|---|---|
| ![](screenshots/home.png) | ![](screenshots/biblioteca.png) | ![](screenshots/categoria.png) | ![](screenshots/arrastando.png) |

## Como instalar

1. Baixe o APK no celular e abra o arquivo.
2. Se pedir, permita "instalar apps desconhecidos" para o navegador ou gerenciador de arquivos.
3. Abra o **Lista** e toque no aviso "Toque para usar o Lista como tela inicial"
   (ou vá em Configurações → Apps → Apps padrão → App de tela inicial).

## Visual "Liquid Glass"

- Barra de busca, caixas da Biblioteca, categoria aberta, menus e o botão "Pesquisar" da tela
  inicial são de vidro: translúcidos, com reflexo no alto e borda que brilha.
- No Android 12 ou mais novo (quando o aparelho permite), o papel de parede fica desfocado atrás
  da gaveta, os menus desfocam o que está atrás e a categoria aberta desfoca a Biblioteca.
  Sem esse recurso, o vidro fica mais escuro para continuar legível.
- Toques "gelatina": os itens encolhem ao apertar e voltam com um leve quique; a categoria abre
  crescendo a partir da caixa tocada.
- Dá para desligar o desfoque em: segurar a tela inicial → Efeito vidro.

## Gaveta de apps: Blocos ou Lista

- **Blocos** (padrão): Biblioteca de Apps no estilo do iPhone, com caixas por categoria
  (Sugestões, Adicionados recentemente, Social, Entretenimento, Produtividade e Finanças, Utilitários…).
  Cada caixa mostra 3 ícones; o bloquinho de 4 ícones pequenos abre a categoria inteira.
  Tocar na busca mostra todos os apps de A a Z.
- **Lista**: todos os apps em ordem alfabética, com a barra de letras.
- **Abrir a gaveta**: para o lado (padrão, como as páginas do iPhone) ou para cima.

Troque em: segurar a tela inicial → Gaveta de apps / Abrir a gaveta. Algumas linhas da tabela
abaixo valem só para o modo "para cima".

## Como usar

| Onde | Gesto | O que faz |
|---|---|---|
| Tela inicial | arrastar para cima em qualquer lugar | a lista aparece e segue o dedo (sobe e desce); ao soltar, continua deslizando |
| Tela inicial | deslizar para cima começando na parte de baixo (abaixo dos apps fixados) | painel "Recentes" com os últimos apps usados; tocar volta para o app |
| Tela inicial | arrastar para baixo | abre a busca com o teclado (ou as notificações, se preferir, nas opções) |
| Tela inicial | tocar e arrastar na borda direita (tracinho) | pula direto pelas letras, A a Z |
| Tela inicial | tocar e segurar um espaço vazio | opções (borda direita, deslizar para baixo, teclado, apps ocultos, papel de parede) |
| Tela inicial | tocar no relógio / na data | abre alarmes / agenda |
| Tela inicial | segurar a tela → Adicionar widget | coloca um widget de outro app abaixo do relógio (ex.: barra de pesquisa do Google) |
| Tela inicial | tocar e segurar um widget | aumentar/diminuir altura ou remover |
| Tela inicial | tocar e segurar um app fixado | mover, renomear, remover, atalhos do app |
| Lista | digitar na busca | filtra na hora (ignora acentos, aceita iniciais: "gm" → Google Maps) |
| Lista | Enter no teclado | abre o primeiro resultado (ou busca na web se nada for encontrado) |
| Lista | arrastar o dedo na barra de letras à direita | rola acompanhando o dedo, letra por letra |
| Lista | deslizar para baixo no topo / voltar | volta para a tela inicial |
| Lista | tocar e segurar um app | fixar na tela inicial, renomear, ocultar, informações, desinstalar |

**Recentes:** o Android não deixa um launcher de terceiros abrir a tela de apps abertos do sistema
sem um serviço de Acessibilidade, e o Google Play Protect bloqueia APKs com Acessibilidade. Por isso o
painel "Recentes" é do próprio Lista: mostra os apps abertos pelo Lista e, se você ativar
"Acesso aos dados de uso" (Configurações → Apps → Acesso especial), também os abertos por
notificações e links. A tela de apps abertos do sistema continua acessível de dentro de qualquer app
(deslizar de baixo e segurar) ou pelo botão de recentes, se usar a navegação por botões.

Na primeira vez, Telefone, WhatsApp, Mensagens, Câmera e Navegador já aparecem fixados (se estiverem
instalados). A tela inicial comporta até 8 apps.

## Compilar

Requer JDK 17+ e o Android SDK (platform 36).

```bash
echo "sdk.dir=/caminho/para/android-sdk" > local.properties
./gradlew testReleaseUnitTest assembleRelease
# APK em app/build/outputs/apk/release/app-release.apk
```

O app é Kotlin puro, sem bibliotecas externas. A fonte é a [Manrope](https://github.com/sharanda/manrope)
(licença SIL OFL, ver `FONT-LICENSE-OFL.txt`).

Capturas de tela sem emulador (Robolectric):

```bash
SCREENSHOT_DIR=/tmp/telas ./gradlew testReleaseUnitTest -Pscreenshots
```

`app/debug.keystore` é uma chave de **depuração** (senha `android`) versionada de propósito, para que
qualquer build tenha a mesma assinatura e atualize o app já instalado. Não serve para publicar na
Play Store: para isso, crie uma chave própria e mantenha-a fora do repositório.

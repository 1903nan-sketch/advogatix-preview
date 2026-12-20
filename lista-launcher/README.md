# Lista — launcher minimalista para Android

Tela inicial em forma de lista: o relógio, a data e os apps que você escolher, com ícones pequenos
(coloridos, discretos em preto e branco ou sem ícones, nas opções).

**APK pronto:** [`apk/Lista-Launcher-1.6.apk`](apk/Lista-Launcher-1.6.apk) (~140 KB, Android 8.0 ou mais novo)

| Tela inicial | Arrastando na tela | Arrastando na borda | Menu do app |
|---|---|---|---|
| ![](screenshots/home.png) | ![](screenshots/arrastando.png) | ![](screenshots/borda.png) | ![](screenshots/menu.png) |

## Como instalar

1. Baixe o APK no celular e abra o arquivo.
2. Se pedir, permita "instalar apps desconhecidos" para o navegador ou gerenciador de arquivos.
3. Abra o **Lista** e toque no aviso "Toque para usar o Lista como tela inicial"
   (ou vá em Configurações → Apps → Apps padrão → App de tela inicial).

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

<div align="center">

# 🎵 Nexus Media

**Veja e controle sua música — do Spotify ou do PC — sem sair do Minecraft.**
**See and control your music — from Spotify or your PC — without leaving Minecraft.**

Overlay de "tocando agora" com capa do álbum, equalizador em tempo real, vários temas e controle total.

Minecraft **1.20.1** · **Fabric** · **Windows 10/11**

</div>

---

## 🇧🇷 Português

### O que é

O **Nexus Media** mostra o que está tocando no seu PC (Spotify, navegador, qualquer player do Windows) dentro do Minecraft, com um overlay bonito que pega as cores da capa. Também tem **integração direta com o Spotify**: dá pra buscar e tocar músicas por um painel dentro do jogo.

### ✨ Funcionalidades

- 🎧 **Controle de mídia do PC** — lê o que toca no Windows (Spotify, navegador, etc.)
- 🟢 **Integração Spotify** — buscar e tocar músicas por um painel no jogo
- ⏯ **Controles** — play/pause, próxima/anterior, seek, volume, shuffle e repeat
- 🖼 **Capa do álbum** + cores extraídas dela
- 📊 **Equalizador em tempo real** reagindo ao áudio
- 💿 **CD girando** na hotbar — e na tela inicial
- 🔔 **Notificações** quando troca de faixa / dá play / pausa
- 🎨 **7 temas** — Escuro, Claro, **Liquid Glass**, Neon, Aurora, **Hotbar**, Auto
- 🪟 **Painel único** — busca, controles, conectar e ajustes num lugar só
- ↔️ **Redimensionável e movível**

### 📋 Requisitos

- Minecraft **1.20.1** + **Fabric Loader**
- **Fabric API** (obrigatório)
- **Windows 10/11** (os recursos de mídia são só Windows)
- Java 17+

Nada mais precisa ser instalado — o resto já vem embutido.

### 📥 Instalação

1. Instale o **Fabric Loader** para 1.20.1.
2. Baixe a **Fabric API** e jogue na pasta `mods`.
3. Coloque o `nexusmedia-x.y.z.jar` na pasta `mods`.
4. Abra o jogo!

### 🎵 Configurar o Spotify (uma vez, grátis)

O mod **não** traz credenciais compartilhadas — cada um cria seu app grátis. Só precisa do **Client ID** (sem Client Secret, pois usa o fluxo seguro **PKCE**).

1. Acesse o **Spotify Developer Dashboard**: https://developer.spotify.com/dashboard
2. Faça login e clique em **Create App**.
3. Em **Redirect URIs**, adicione **exatamente**: `http://127.0.0.1:8888/callback`
4. Marque **Web API**, salve e copie o **Client ID**.
5. No jogo, aperte **`B`** → cole o **Client ID** → **Salvar ID**.
6. Clique **Conectar Spotify** → autorize no navegador → pronto!
7. Use o botão **Fonte: Spotify** pra puxar do Spotify.

> 💎 **Spotify Premium** é necessário para *controlar* a reprodução (tocar, pular, volume) — limitação do Spotify, não do mod. Contas **Free** ainda podem buscar e ver o que toca.

### ⌨️ Teclas (configuráveis em Opções → Controles)

| Tecla | Ação |
|-------|------|
| `B` | Abrir o painel |
| `O` | Ajustes (tema / tamanho / posição) |
| `M` | Mostrar / ocultar overlay |
| `J` | Trocar tema |
| `P` | Play / Pause |
| `[` `]` | Anterior / Próxima |
| `-` `=` | Volume − / + |
| `\` | Mutar |

---

## 🇺🇸 English

### What it is

**Nexus Media** shows what's playing on your PC (Spotify, browser, any Windows player) inside Minecraft, with a sleek overlay that picks up the album's colors. It also has **direct Spotify integration**: search and play tracks from an in-game panel.

### ✨ Features

- 🎧 **PC media control** — reads whatever is playing on Windows
- 🟢 **Spotify integration** — search and play tracks from an in-game panel
- ⏯ **Controls** — play/pause, next/previous, seek, volume, shuffle & repeat
- 🖼 **Album artwork** + colors extracted from the cover
- 📊 **Real-time audio equalizer** that reacts to the music
- 💿 **Spinning CD** on your hotbar — and on the main menu
- 🔔 **Notifications** on track change / play / pause
- 🎨 **7 themes** — Dark, Light, **Liquid Glass**, Neon, Aurora, **Hotbar**, Auto
- 🪟 **Unified panel** — search, controls, connect & settings in one place
- ↔️ **Resizable & movable**

### 📋 Requirements

- Minecraft **1.20.1** + **Fabric Loader**
- **Fabric API** (required)
- **Windows 10/11** (media features are Windows-only)
- Java 17+

Nothing else to install — everything needed is bundled.

### 📥 Installation

1. Install **Fabric Loader** for 1.20.1.
2. Download **Fabric API** and drop it in your `mods` folder.
3. Put `nexusmedia-x.y.z.jar` in your `mods` folder.
4. Launch the game!

### 🎵 Spotify Setup (one-time, free)

The mod does **not** ship shared credentials — each user creates a free app. It only needs your **Client ID** (no Client Secret — it uses the secure **PKCE** flow).

1. Open the **Spotify Developer Dashboard**: https://developer.spotify.com/dashboard
2. Sign in and click **Create App**.
3. In **Redirect URIs**, add **exactly**: `http://127.0.0.1:8888/callback`
4. Check **Web API**, save and copy your **Client ID**.
5. In Minecraft, press **`B`** → paste your **Client ID** → **Save ID**.
6. Click **Connect Spotify** → authorize in your browser → done!
7. Use the **Source: Spotify** button to pull from Spotify.

> 💎 **Spotify Premium** is required to *control* playback (play, skip, volume) — a Spotify limitation, not the mod's. **Free** accounts can still search and view what's playing.

### ⌨️ Keybinds (rebindable in Options → Controls)

| Key | Action |
|-----|--------|
| `B` | Open the panel |
| `O` | Settings (theme / size / position) |
| `M` | Show / hide overlay |
| `J` | Cycle theme |
| `P` | Play / Pause |
| `[` `]` | Previous / Next |
| `-` `=` | Volume − / + |
| `\` | Mute |

---

## 🏗️ Build (PT/EN)

O mod tem duas partes / The mod has two parts:

1. **`helper-csharp/`** — programa nativo em C# (.NET 8) que conversa com a API de mídia do Windows e a Web API do Spotify. Compilado em modo *self-contained* (o usuário final **não** precisa do .NET). / A native C# (.NET 8) helper, published *self-contained* (end users **don't** need .NET).
2. **mod Fabric (Java 17)** — empacota o `.exe` e desenha tudo. / Fabric mod that bundles the `.exe` and renders everything.

```bash
# 1) Compilar o helper / build the helper  (needs .NET 8 SDK)
cd helper-csharp
dotnet publish -c Release
# copie o exe para os recursos / copy the exe into resources:
#   bin/Release/net8.0-windows10.0.19041.0/win-x64/publish/nexus-media-helper.exe
#   -> src/main/resources/helper/nexus-media-helper.exe

# 2) Compilar o mod / build the mod  (needs JDK 17)
./gradlew build
# resultado / output: build/libs/nexusmedia-x.y.z.jar
```

> ⚠️ No Windows, evite compilar dentro de pastas sincronizadas (OneDrive) — pode travar arquivos. /
> On Windows, avoid building inside synced folders (OneDrive) — it can lock files.

## 🛡️ Transparência / Transparency

O Nexus Media embute um pequeno **helper nativo** que lê a API de mídia do Windows e a Web API do Spotify. Ele roda **localmente** e não envia nada para lugar nenhum. Código aberto. /
Nexus Media bundles a small **native helper** that talks to the Windows media API and the Spotify Web API. It runs **locally** and sends nothing anywhere. Open source.

## 📦 Plataformas / Platforms

**Agora / Now:** Fabric · **Em breve / Soon:** Forge · NeoForge

## 📄 Licença / License

[MIT](LICENSE)

<div align="center">

### 🚀 Fique no jogo. Controle sua música. / Stay in the game. Control your music.

</div>

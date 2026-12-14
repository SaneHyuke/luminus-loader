<div align="center">
  <img src=".github/assets/luminus-banner.svg" alt="LUMINUS DSU Loader Banner" width="850">
</div>

<div align="center">

![Version](https://img.shields.io/badge/version-2.6.1-yellow)
![Platform](https://img.shields.io/badge/platform-Android%209%2B%20%2F%20DSU-blue)
![Modes](https://img.shields.io/badge/modes-Shizuku%20%7C%20Root%20%7C%20ADB-orange)
![Languages](https://img.shields.io/badge/languages-PT%20%2F%20EN%20%2F%20ES-green)
[![Website](https://img.shields.io/badge/website-sanehyuke.github.io%2Fluminus--loader-purple)](https://sanehyuke.github.io/luminus-loader/)

</div>

# LUMINUS DSU Loader 2.6.1

**Desenvolvedor:** Sane Hyuke

O LUMINUS prepara imagens GSI `.img`, `.raw`, `.gz` (gzip), `.xz` e pacotes `.zip` (com `system.img`/`system.raw`) para iniciar o Dynamic System Update (DSU). O fluxo oferece download por URL, inspeção de metadados da GSI (build.prop), extração em streaming com progresso, detecção/conversão automática de **Android Sparse Image**, diagnóstico de compatibilidade do dispositivo, execução via **Shizuku (recomendado sem Root)**, **Root** ou **ADB (PC)**, interface em PT/EN/ES e avisos de backup/uso temporário.

---

## 🚀 Novidades

### Versão 2.6.1

| Recurso | Descrição |
|---------|-----------|
| **HTTP downloads** | `usesCleartextTraffic` habilitado para suportar mirrors `http://` de GSIs no Android 9+ |

### Versão 2.6.0

| Recurso | Descrição |
|---------|-----------|
| **GSI Info (build.prop)** | Após preparar a imagem, o LUMINUS analisa metadados (Android, ABI, patch de segurança, build) por scan em streaming e alerta se a arquitetura da GSI pode ser incompatível com o dispositivo |
| **Download via URL** | Cole um link direto (`.img/.raw/.gz/.xz/.zip`), acompanhe progresso/velocidade e envie o arquivo automaticamente para o fluxo de preparação |
| **Fontes de GSIs** | Atalhos para projetos populares (TrebleDroid/phhusson, LineageOS GSI/AndyYan, PixelOS, Evolution X) + dica bvN/bgN/VNDK Lite |
| **Mantém** | Conversão automática de **Android Sparse** para raw, modo ZIP (extrair/direct), presets de userdata, cache manager, Shizuku/Root/ADB e diagnóstico de dispositivo |

---

## 📦 Suporte a Imagens

| Formato | Extensões | Observações |
|---------|-----------|-------------|
| Raw | `.img`, `.raw` | Imagens brutas |
| Gzip | `.img.gz`, `.raw.gz` | Compressão gzip |
| XZ | `.img.xz`, `.raw.xz` | Compressão XZ |
| ZIP | `.zip` | Contendo `system.img`/`system.raw` (extração em streaming) |

Preparação em streaming (buffer 128 KB), com progresso e cancelamento.

---

## 🔧 Instalação e Modos

| Modo | Descrição |
|------|-----------|
| **Shizuku** (recomendado sem Root) | Serviço Shizuku ativo + permissão concedida; executa o DSU com privilégios de shell |
| **Root** | Detecta `su` e solicita autorização |
| **ADB** | Copia o comando para execução em um PC com ADB |

O app dispara o DSU via `com.android.dynsystem/.VerificationActivity` (`android.os.image.action.START_INSTALL`). A disponibilidade varia por fabricante (Samsung/One UI pode exigir bootloader desbloqueado e flags adicionais).

---

## 📏 Tamanhos e Streaming

Valores em GB (1 GB = 1.073.741.824 bytes), enviados em bytes. Mínimo de `system` baseado no tamanho real descompactado; recomendado +12%.

---

## 🛠️ Build e Testes

**Requisitos:**
- JDK 17+
- Android SDK Platform 37
- Build Tools 37.0.0

**Comandos:**
```sh
./gradlew testDebugUnitTest
./gradlew assembleDebug
```

**Release assinado** (quando variáveis definidas):
```sh
KEYSTORE_PATH=... KEYSTORE_PASSWORD=... KEY_ALIAS=... KEY_PASSWORD=... ./gradlew assembleRelease
```

---

## 🔄 GitHub Actions

CI executa testes e publica APK debug `luminus-dsu-loader-2.6.1-debug`. Release workflow (padrão `2.6.1`) gera APK release assinado quando há secrets de keystore (fallback debug) e publica no GitHub Release.

> **Nota:** APKs de CI/fallback podem ser debug-assinados; não são builds de distribuição Play Store.

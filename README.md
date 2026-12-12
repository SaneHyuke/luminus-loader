# LUMINUS DSU Loader 2.6.1

**Desenvolvedor:** Sane Hyuke

O LUMINUS prepara imagens GSI `.img`, `.raw`, `.gz` (gzip), `.xz` e pacotes `.zip` (com `system.img`/`system.raw`) para iniciar o Dynamic System Update (DSU). O fluxo oferece download por URL, inspeção de metadados da GSI (build.prop), extração em streaming com progresso, detecção/conversão automática de **Android Sparse Image**, diagnóstico de compatibilidade do dispositivo, execução via **Shizuku (recomendado sem Root)**, **Root** ou **ADB (PC)**, interface em PT/EN/ES e avisos de backup/uso temporário.

## Novidades (2.6.1)

- **HTTP downloads**: `usesCleartextTraffic` habilitado para suportar mirrors `http://` de GSIs no Android 9+.

## Novidades (2.6.0)

- **GSI Info (build.prop)**: após preparar a imagem, o LUMINUS analisa metadados (Android, ABI, patch de segurança, build) por scan em streaming e alerta se a arquitetura da GSI pode ser incompatível com o dispositivo.
- **Download via URL**: cole um link direto (`.img/.raw/.gz/.xz/.zip`), acompanhe progresso/velocidade e envie o arquivo automaticamente para o fluxo de preparação.
- **Fontes de GSIs**: atalhos para projetos populares (TrebleDroid/phhusson, LineageOS GSI/AndyYan, PixelOS, Evolution X) + dica bvN/bgN/VNDK Lite.
- Mantém: conversão automática de **Android Sparse** para raw, modo ZIP (extrair/direct), presets de userdata, cache manager, Shizuku/Root/ADB e diagnóstico de dispositivo.

## Suporte a imagens

- `.img` / `.raw` (raw)
- `.img.gz` / `.raw.gz` (gzip)
- `.img.xz` / `.raw.xz` (XZ)
- `.zip` contendo `system.img`/`system.raw` (extração em streaming)

Preparação em streaming (buffer 128 KB), com progresso e cancelamento.

## Instalação e modos

- **Shizuku (recomendado sem Root):** serviço Shizuku ativo + permissão concedida; executa o DSU com privilégios de shell.
- **Root:** detecta `su` e solicita autorização.
- **ADB:** copia o comando para execução em um PC com ADB.

O app dispara o DSU via `com.android.dynsystem/.VerificationActivity` (`android.os.image.action.START_INSTALL`). A disponibilidade varia por fabricante (Samsung/One UI pode exigir bootloader desbloqueado e flags adicionais).

## Tamanhos

Valores em GB (1 GB = 1.073.741.824 bytes), enviados em bytes. Mínimo de `system` baseado no tamanho real descompactado; recomendado +12%.

## Build e testes

Requer JDK 17+ e Android SDK Platform 37 / Build Tools 37.0.0.

```sh
./gradlew testDebugUnitTest
./gradlew assembleDebug
```

Release assinado (quando variáveis definidas):

```sh
KEYSTORE_PATH=... KEYSTORE_PASSWORD=... KEY_ALIAS=... KEY_PASSWORD=... ./gradlew assembleRelease
```

## GitHub Actions

CI executa testes e publica APK debug `luminus-dsu-loader-2.6.1-debug`. Release workflow (padrão `2.6.1`) gera APK release assinado quando há secrets de keystore (fallback debug) e publica no GitHub Release.

> APKs de CI/fallback podem ser debug-assinados; não são builds de distribuição Play Store.

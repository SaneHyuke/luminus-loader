# LUMINUS DSU Loader 2.5.0

**Desenvolvedor:** Sane Hyuke

O LUMINUS prepara imagens GSI `.img`, `.raw`, `.gz` (gzip), `.xz` e pacotes `.zip` (com `system.img`/`system.raw`) para iniciar o Dynamic System Update (DSU). O fluxo oferece configuração de tamanhos, extração em streaming com progresso, detecção/conversão automática de **Android Sparse Image**, diagnóstico de compatibilidade do dispositivo, execução via **Shizuku (recomendado sem Root)**, **Root** ou **ADB (PC)**, interface em português, inglês e espanhol, e avisos de backup/uso temporário.

## Novidades (2.5.0)

- Detecção automática de **Android Sparse Image** (`0xED26FF3A`) e conversão em streaming para `raw` antes do empacotamento (compatível com o `com.android.dynsystem`).
- Modo ZIP: ao detectar pacote `.zip` com partições, escolha entre **Extrair system** (recomendado, permite conversão sparse e cálculo de tamanho) ou **Usar ZIP direto** (multi-partição / nativo).
- Presets rápidos de tamanho de `userdata` (2/4/8/16 GB) e envio de `KEY_USERDATA_SIZE` na instalação.
- Gerenciador de cache: exibe espaço usado pelo LUMINUS e permite limpar arquivos temporários extraídos.
- Build de release com assinatura opcional por variáveis de ambiente (`KEYSTORE_PATH`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`) e R8/minify habilitado no release.

## Suporte a imagens

- `.img` / `.raw` (raw)
- `.img.gz` / `.raw.gz` (gzip)
- `.img.xz` / `.raw.xz` (XZ)
- `.zip` contendo `system.img`/`system.raw` (extração em streaming)

A preparação é feita em streaming (buffer 128 KB), com barra de progresso, bytes processados e opção de cancelar.

## Instalação e modos

- **Shizuku (recomendado sem Root):** requer o app Shizuku em execução e permissão concedida. O LUMINUS envia o comando de instalação com privilégios de shell.
- **Root:** detecta `su` e solicita autorização ao gerenciador Root quando necessário.
- **ADB:** copia o comando exibido para execução em um computador com ADB conectado ao dispositivo.

O app inicia o DSU pelo `com.android.dynsystem/.VerificationActivity` (ação `android.os.image.action.START_INSTALL`) usando o arquivo preparado. A disponibilidade varia conforme Android/fabricante (Samsung/One UI pode exigir bootloader desbloqueado e flags adicionais).

O app confirma que o comando foi enviado; não acompanha o progresso interno do serviço DSU. Observe a notificação do sistema "Atualizações dinâmicas do sistema" e reinicie quando solicitado. O DSU é temporário; reiniciar normalmente retorna ao sistema original.

## Tamanhos

Os campos são exibidos em GB (1 GB = 1.073.741.824 bytes) e enviados ao sistema em bytes. O tamanho mínimo de `system` deriva do tamanho real descompactado da imagem; o recomendado acrescenta 12%. O app valida os tamanhos e o espaço livre reportado pelo armazenamento em tempo real.

## Build e testes

Requer JDK 17 ou superior e Android SDK Platform 37 / Build Tools 37.0.0.

```sh
./gradlew testDebugUnitTest
./gradlew assembleDebug
```

Release (assinado quando variáveis de keystore estiverem definidas):

```sh
KEYSTORE_PATH=... KEYSTORE_PASSWORD=... KEY_ALIAS=... KEY_PASSWORD=... ./gradlew assembleRelease
```

## GitHub Actions

O workflow de CI executa testes unitários e publica o APK debug como artefato `luminus-dsu-loader-2.5.0-debug`. **Build and publish release** usa `2.5.0` como versão padrão, gera APK release assinado quando os secrets de keystore existem (fallback para debug), e publica o artefato/anexo no GitHub Release.

> APKs de CI/fallback podem ser debug-assinados; não são builds de distribuição Play Store.

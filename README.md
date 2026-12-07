# LUMINUS DSU Loader 2.4.0

**Desenvolvedor:** Sane Hyuke

O LUMINUS prepara imagens GSI `.img`, `.raw`, `.gz` (gzip), `.xz` e pacotes `.zip` (com `system.img`/`system.raw`) para iniciar o Dynamic System Update (DSU). O fluxo oferece configuração de tamanhos, extração em streaming com progresso, diagnóstico de compatibilidade do dispositivo, execução via **Shizuku (recomendado sem Root)**, **Root** ou **ADB (PC)**, interface em português, inglês e espanhol, e avisos de backup/uso temporário.

## Novidades (2.4.0)

- Suporte a imagens `.img.xz` / `.raw.xz` (extração em streaming com XZ).
- Suporte a `.zip` contendo `system.img`/`system.raw` (extração em streaming do ZIP, com cálculo do tamanho real descompactado).
- Extração/preparação em streaming (buffer de 128 KB), com barra de progresso, bytes processados e opção de cancelar.
- Modo **Shizuku** (UID shell, sem PC e sem Root) para disparar o DSU via `am start-activity`.
- Diagnóstico do dispositivo: partições dinâmicas, presença da atividade DSU, status Root/Shizuku e avisos para Samsung/OEM.
- Painel pós-disparo com botão **Reiniciar para DSU** (Root/Shizuku).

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

## GitHub Actions

O workflow de CI gera e publica o APK debug como artefato `luminus-dsu-loader-2.4.0-debug`. **Build and publish release** usa `2.4.0` como versão padrão, cria a tag correspondente e publica o APK como artefato e anexo do GitHub Release. O `versionName` do APK permanece `2.4.0`.

> APK assinado em modo debug; não é build de distribuição Play Store.

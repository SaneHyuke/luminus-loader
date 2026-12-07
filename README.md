# LUMINUS DSU Loader 2.3.0

**Desenvolvedor:** Sane Hyuke

O LUMINUS prepara imagens GSI `.img`, `.raw` e gzip para iniciar o Dynamic System Update (DSU). O fluxo oferece configuração de tamanhos, execução de comando via ADB ou tentativa direta com Root, interface em português, inglês e espanhol, e avisos para backup e uso temporário.

## Instalação e limitações

- **ADB:** copie o comando exibido e execute-o em um computador com ADB conectado ao dispositivo.
- **Root:** o app detecta o executável `su` e solicita autorização ao gerenciador Root somente quando necessário. A execução depende de Root funcional e do DSU Loader fornecido pelo sistema.
- O acesso ao `DynamicSystemClient` é uma API de sistema/oculta e exige permissões indisponíveis para um APK comum. O app não depende dela: tenta iniciar o DSU Loader do sistema por comando de shell (ADB ou `su`). A disponibilidade da atividade varia conforme Android/fabricante; se o comando falhar, use o modo ADB ou o DSU Loader do próprio sistema.
- Pacotes DSU em ZIP são identificados, mas ainda não preparados para instalação.
- O app confirma que o comando foi enviado; não acompanha progresso interno do serviço DSU. Reinicie quando o sistema solicitar. O DSU é temporário; reiniciar normalmente retorna ao sistema original.
- O APK publicado é debug-assinado e não é uma versão de distribuição pela Play Store.

## Tamanhos

Os campos são exibidos em GB (1 GB = 1.073.741.824 bytes) e enviados ao sistema em bytes. O tamanho mínimo de `system` deriva do tamanho descompactado da imagem; o recomendado acrescenta 12%. O app valida os tamanhos e o espaço livre reportado pelo armazenamento do app em tempo real.

## Build e testes

Requer JDK 17 ou superior e Android SDK Platform 37 / Build Tools 37.0.0.

```sh
./gradlew testDebugUnitTest
./gradlew assembleDebug
```

## GitHub Actions

O workflow de CI gera e publica o APK debug como artefato `luminus-dsu-loader-2.3.0-debug`. **Build and publish release** usa `2.3.0` como versão padrão, cria a tag correspondente e publica o APK como artefato e anexo do GitHub Release. O `versionName` do APK permanece `2.3.0`.

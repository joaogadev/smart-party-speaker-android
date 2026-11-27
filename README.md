# Smart Party Speaker — Android

Primeira versão mínima do aplicativo Android em Kotlin. O celular reproduz **um arquivo de áudio escolhido pelo usuário**, envia o som à saída Bluetooth ativa (por exemplo, a JBL pareada ao celular) e ajusta o volume **dessa reprodução** pelo nível recebido do ESP32. Sem login, servidor, streaming ou bibliotecas de interface.

## O que funciona no aplicativo

1. Pareie a JBL com o celular nas configurações do Android e selecione-a como saída de áudio.
2. Abra a pasta do projeto no VS Code e execute a tarefa `Android: launch app on device` em um celular com Android 8.0 ou mais recente. Para usar BLE, teste em aparelho físico.
3. Toque em **Escolher arquivo de áudio** e escolha uma música acessível ao Android; toque em **Reproduzir / Pausar**.
4. Mova a barra de **Teste manual**: 100% dá volume normal, 50% reduz o volume, 0% pausa. Ao sair de 0%, só retoma automaticamente se a pausa foi causada pelo copo.
5. Quando o firmware do ESP32 convencional anunciar o serviço descrito abaixo, toque em **Conectar ao ESP32**. O app passa a receber as notificações e atualizar o mesmo controle.

## Contrato BLE para integrar ao firmware

| Campo | Valor |
| --- | --- |
| Nome anunciado | `SmartPartySpeaker` |
| Serviço GATT | `426d1000-7267-4bc5-a12a-f9647d1ba001` |
| Característica de nível | `426d1001-7267-4bc5-a12a-f9647d1ba001` |
| Propriedades | `NOTIFY` e descritor CCCD `0x2902` |
| Payload | **um byte sem sinal** (inteiro de `0` a `100`) |

O ESP32-C3 continua medindo o sensor com a calibração atual e envia o **percentual** ao ESP32 convencional por ESP-NOW. O ESP32 convencional anuncia o BLE e notifica o percentual ao celular sempre que recebe uma nova medição. Envie também uma notificação inicial após o cliente habilitar o CCCD, para que o app não comece com o valor padrão de 100% por muito tempo. Leituras fora de 0–100 são ignoradas. **O app não envia áudio ao ESP32**: o Android transmite o áudio à JBL pelo Bluetooth de áudio do próprio celular.

## Organização

- `MainActivity.kt`: tela, permissões e seleção do arquivo.
- `BleCupClient.kt`: busca, conexão GATT e leitura de notificações BLE.
- `MusicController.kt`: reprodução e ajuste do volume, com pausa/retomada pelo copo.

## Limites desta primeira entrega

O áudio precisa estar em um arquivo que o seletor do Android consiga abrir. Áudio reproduzido por Spotify/YouTube e outras aplicações não é controlado por esta versão. A reprodução fica ativa enquanto a tela do app estiver aberta; ao fechar a tela o player e a conexão BLE são encerrados. O BLE depende de um firmware compatível com o contrato acima. O arquivo de áudio pode estar em armazenamento local ou em um provedor que forneça uma URI reproduzível ao Android.

## Compilar e executar

Abra esta pasta no VS Code. As tarefas em `.vscode/tasks.json` usam o Gradle Wrapper 8.11.1, o JDK 23 desta máquina e o Android SDK local em `.android-sdk` (ignorado pelo Git). Use **Terminal > Run Build Task** para gerar o APK ou **Terminal > Run Task > Android: launch app on device** para instalar e abrir no celular. O APK gerado fica em `app/build/outputs/apk/debug/app-debug.apk`.

Em outra máquina, instale a plataforma Android 35, o Build Tools 35.0.0 e o Platform Tools; ajuste os caminhos de `JAVA_HOME` e `ANDROID_HOME` nas tarefas do VS Code. Pelo terminal, execute `gradlew.bat :app:assembleDebug` com essas variáveis definidas.

Para executar em um celular, habilite a depuração USB, conecte o aparelho e use `adb install -r app/build/outputs/apk/debug/app-debug.apk`. O app requer Android 8.0 ou mais recente; o BLE precisa de um aparelho físico e de firmware compatível no ESP32.

Configuração: Android Gradle Plugin `8.9.2`, Kotlin `2.0.21` e `compileSdk 35`.
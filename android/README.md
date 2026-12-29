# Zeus — App Android Nativo (Kotlin)

Gerenciador de arquivos Android nativo, desenvolvido do zero em Kotlin, com functions
equivalentes ao RS File Manager (código 100% original).

## Functions incluidas

- **Navegador de arquivos** — Storage Access Framework (SAF), navega pastas do dispositivo
- **ZIP** — comprima arquivos selecionados e extraia .zip (java.util.zip)
- **Visualizadores** — abre imagem/texto/PDF com apps externos via Intent
- **Themes** — claro/escuro/sistema (DayNight)
- **🔒 Vault/Cofre** — criptografia AES-GCM com Android Keystore
- **FTP Client** — FTP/FTPS (Apache Commons Net)
- **SFTP Client** — SSH File Transfer (JSch), senha ou chave privada
- **App Manager** — lista apps instalados, desinstala (intent do sistema) e instala .apk via SAF
- **Cloud (WebDAV)** — liste, navegue e baixe arquivos de servidores WebDAV (Nextcloud, ownCloud, Synology, próprio)
- **Root Helper** — executa comandos como root via `su` (requer dispositivo root)

## Requisitos

- Android Studio (Koala ou superior)
- JDK 17
- Android SDK 34

## Como compilar

1. Abra o Android Studio e escolha **Open**, seleccionando a pasta `android/` deste repo.
2. Aguarde o Gradle sincronizar (ele irá baixar as dependências).
3. Conecte um dispositivo Android ou inicie um emulador (API 26+).
4. Clique em **Run** (▷) para compilar e instalar o APK.

Ou pela linha de comando (com Android SDK configurado):

```bash
cd android
./gradlew assembleDebug   # gera app/build/outputs/apk/debug/app-debug.apk
```

## Estrutura

```
android/
  settings.gradle.kts
  build.gradle.kts
  gradle.properties
  app/
    build.gradle.kts
    proguard-rules.pro
    src/main/
      AndroidManifest.xml
      java/com/zeus/filemanager/
        MainActivity.kt    # browser SAF, ZIP, viewers, themes
        VaultActivity.kt   # UI do cofre
        Vault.kt           # crypto AES-GCM (Keystore)
        FtpClient.kt       # cliente FTP/FTPS
        SftpClient.kt      # cliente SFTP (JSch)
        AppManagerActivity.kt # gerenciador de apps
        CloudManager.kt    # cliente WebDAV (OkHttp)
        CloudActivity.kt   # UI do cloud
        RootHelper.kt      # comandos root via su
      res/
        layout/ values/ values-night/ drawable/ xml/
```

## Notas

- **Não compilado neste ambiente** (sem Android SDK). O código segue padrões padrão,
  mas pode exigir pequenos ajustes no Android Studio.
- Root Helper requer dispositivo com root e binário `su` disponível.
## Cloud

O cliente cloud incluído usa **WebDAV** e funciona com servidores que suportem
esse protocolo (Nextcloud, ownCloud, Synology NAS, servidor próprio etc.). Basta
informar a URL do endpoint WebDAV, usuário e senha.

Para **Google Drive** ou **Dropbox** especificamente, é necessário configurar
OAuth 2.0:
- Criar um projeto no Google Cloud Console (Drive API) ou app no Dropbox,
- Obter um OAuth client ID,
- Implementar o fluxo de autenticação com a SDK oficial.

Esses passos exigem credenciais suas e não são incluidos nesta base.

Cast/TV não incluido.

## Licença

Código original desenvolvido para o Zeus. Não contém código de terceiros.

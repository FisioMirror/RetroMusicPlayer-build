# Configuración OAuth oficial — Drive y Spotify

## Regla de seguridad

La app usa **Authorization Code + PKCE**. Para una app instalada el cliente es público: se necesita el **Client ID**, pero **no se debe incrustar ni pedir el client secret en el APK**. Las credenciales se configuran fuera del repositorio y nunca se publican en commits, logs o capturas.

## Google Drive

1. Abrí [Google Cloud Console](https://console.cloud.google.com/) y creá o seleccioná un proyecto.
2. En **APIs & Services → Library**, buscá y habilitá **Google Drive API**.
3. En **APIs & Services → OAuth consent screen**:
   - Elegí **External** para uso personal/pruebas, completá nombre de la app, email de soporte y datos solicitados.
   - En **Data Access → Scopes**, agregá solamente `https://www.googleapis.com/auth/drive.file`.
   - Si la app queda en **Testing**, agregá tu cuenta Google como **Test user**.
4. En **APIs & Services → Credentials → Create Credentials → OAuth client ID**:
   - Para una app instalada con PKCE, la opción habitual es **Desktop app**.
   - Si elegís **Android**, como en la captura, completá estos campos:
     - **Nombre**: un nombre libre para identificar el cliente en Console.
     - **Nombre del paquete**: `code.name.monkey.retromusic.debug` para los APK debug; `code.name.monkey.retromusic` para release. El sufijo `.debug` viene de `applicationIdSuffix` en `app/build.gradle.kts`.
     - **Huella digital para la certificación SHA-1**: la del certificado que firma el APK que vas a instalar, no un SHA-256 ni una huella del keystore sin firmar. Podés obtenerla directamente del APK debug compilado:
       ```bash
       keytool -printcert -jarfile app/build/outputs/apk/normal/debug/app-normal-debug.apk | grep 'SHA1:'
       ```
       Para fdroid usá la ruta equivalente del APK. Si usás Play App Signing, tomá la huella del certificado de firma de Play indicado por Play Console.
   - **Esquema URI personalizado**: la app envía actualmente `retromusic://oauth/callback`. Google desaconseja custom URI schemes en clientes Android; habilitar la casilla no garantiza que el provider lo acepte la URL. La alternativa oficial es **Desktop app + redirect loopback**, pero el receptor loopback todavía no está implementado en esta rama. No registres una URL que la app no puede recibir.
   - **Utilice este cliente para un agente con tecnología de IA**: no es necesario para Drive; dejala desmarcada salvo que uses específicamente ese caso.
   - Copiá únicamente el **Client ID** a `RETRO_DRIVE_CLIENT_ID` en el entorno de build local o en la variable de CI correspondiente. El client secret no se usa en la app.
5. El redirect que la app envía actualmente es exactamente `retromusic://oauth/callback`. Registralo con ese mismo scheme, host y path si el tipo de cliente lo admite.
   - La [documentación oficial de apps instaladas de Google](https://developers.google.com/identity/protocols/oauth2/native-app) advierte que algunos clientes Android/Chrome rechazan custom URI schemes. Si recibís `invalid_request`, `redirect_uri_mismatch` o «Custom URI scheme is not supported on Android or Chrome apps», la alternativa oficial es un redirect loopback `http://127.0.0.1:<puerto>/callback`; esa variante requiere adaptar el receptor local de la app y no debe simularse registrando una URL que la app no atiende.
6. Volvé a compilar después de configurar el Client ID y probá primero con una cuenta de prueba. La app solicitará consentimiento antes de subir o descargar archivos públicos elegidos; el baúl queda excluido.

Referencias oficiales: [Drive API scopes](https://developers.google.com/workspace/drive/api/guides/api-specific-auth) y [OAuth para apps instaladas](https://developers.google.com/identity/protocols/oauth2/native-app).

## Spotify

1. Creá una app en [Spotify Developer Dashboard](https://developer.spotify.com/dashboard).
2. Registrá exactamente `retromusic://oauth/callback` como **Redirect URI**. La documentación de Spotify permite custom schemes para apps móviles y exige coincidencia exacta.
3. Configurá el **Client ID** como `RETRO_SPOTIFY_CLIENT_ID` en el build/CI. Con PKCE no hace falta guardar un client secret en la app.
4. Los scopes solicitados son perfil y lectura/escritura de playlists: `user-read-private`, `playlist-read-private`, `playlist-read-collaborative`, `playlist-modify-private` y `playlist-modify-public`. No se solicita acceso a audio ni a archivos del baúl.

Referencia: [Spotify Redirect URIs](https://developer.spotify.com/documentation/web-api/concepts/redirect_uri) y [Authorization Code with PKCE](https://developer.spotify.com/documentation/web-api/tutorials/code-pkce-flow).

## Cómo leer el error del callback

- **HTTP 400/401 con `invalid_client` o `redirect_uri_mismatch`**: revisá Client ID, tipo de cliente y redirect exacto en el provider.
- **`invalid_grant`**: el código, el verifier PKCE o el redirect no coinciden; volvé a iniciar la autorización.
- **`access_denied`**: el usuario canceló el consentimiento.
- **Error de red/HTTPS con `IOException`, `SSLException` o `SocketException`**: puede ser conexión, proxy/VPN, fecha/hora o TLS local; el mensaje muestra el tipo de excepción sin volcar URLs, tokens ni el mensaje crudo.

La pantalla muestra la etapa lógica (token o perfil), el código HTTP y el detalle del proveedor sanitizado. No se registran tokens ni datos del baúl.

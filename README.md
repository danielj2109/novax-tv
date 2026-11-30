# NOVA X TV

Pantalla de inicio **estilo consola** para un televisor **Challenger con Google TV** (MediaTek, Android 14), **sin root**.

> [!WARNING]
> Se probó en **un solo televisor**. Cambia ajustes del equipo y desactiva el inicio de Google. Úsalo bajo tu propia responsabilidad y ten a mano cómo [volver atrás](#volver-atrás).

## ¿Qué hace?

- **Inicio** con las apps como canales grandes. Se reordenan manteniendo OK. Modo claro u oscuro.
- **Barra lateral** sobre cualquier app: internet, volumen, entradas HDMI, imagen, sonido, temporizador, modo, ajustes, cerrar una app, inicio y apagar.
- **Temporizador** que apaga el televisor del todo.
- **Intro propia** al prender y **animación de apagado** con una nave en líneas.
- Pantalla del **Real Madrid** con el próximo partido y la tabla.
- Música opcional del menú: *Gymnopédie n.º 1* de Erik Satie (dominio público), sintetizada por la propia app.

## Botones del control

| Botón | Qué hace |
|---|---|
| Rueda (ajustes) | Abre o cierra la barra lateral |
| Rojo | Temporizador: 15, 30, 60, 90 minutos o apagado |
| Verde | Lista de entradas HDMI |
| Amarillo | Próximo partido; mantenido, pantalla completa (en el inicio) |
| Azul | Claro u oscuro (en el inicio) |
| Tele | Va a la entrada elegida como televisión; mantenido, se elige |
| Cuenta | Abre las cuentas del televisor *(sin confirmar con el control)* |
| Encendido | Animación y apagado completo *(sin confirmar con el control)* |

Los códigos son los del control **RC-33**: la rueda llega como `KEYCODE_FOCUS` y el botón de la tele como `KEYCODE_GUIDE`. En otro control pueden cambiar.

## Instalar

1. En el televisor: activa las **opciones de desarrollador** y la **depuración**.
2. Desde el computador, con [platform-tools](https://developer.android.com/tools/releases/platform-tools):

```
adb connect IP_DEL_TELEVISOR:5555
adb install -r apk/NOVAX-TV-3.5.apk
adb shell cmd appops set com.novax.tv TURN_SCREEN_ON allow
```

3. Activa **Botones NOVA X TV** en los ajustes de accesibilidad del televisor. También se puede por comando; **ojo**, este reemplaza la lista de servicios que ya tengas:

```
adb shell settings put secure enabled_accessibility_services com.novax.tv/com.novax.tv.BotonesService
adb shell settings put secure accessibility_enabled 1
```

4. Cuando compruebes que NOVA X TV abre bien, desactiva el inicio de Google:

```
adb shell pm disable-user --user 0 com.google.android.apps.tv.launcherx
adb shell pm disable-user --user 0 com.google.android.tungsten.setupwraith
```

> [!CAUTION]
> **No desactives `com.android.tv.settings`.** Sin él el televisor puede quedarse pegado al arrancar.

### Opcional

Bloquear anuncios con DNS privado:

```
adb shell settings put global private_dns_specifier dns.adguard-dns.com
adb shell settings put global private_dns_mode hostname
```

Quitar las fotos de reposo y el apagado por inactividad:

```
adb shell settings put secure screensaver_enabled 0
adb shell settings put secure screensaver_activate_on_sleep 0
adb shell settings put secure screensaver_activate_on_dock 0
adb shell settings put secure sleep_timeout -1
adb shell settings put secure attentive_timeout -1
adb shell settings put system screen_off_timeout 2147483647
```

Al terminar, vuelve a apagar la depuración.

## Volver atrás

Ejecuta `herramientas\RESTAURAR_TV.bat` (con la depuración activada). Reactiva el inicio de Google y las apps de sistema, devuelve los ajustes y quita el permiso de accesibilidad. La app se puede desinstalar después.

## Cómo funciona y límites

- **Apagado sin root:** una app no puede apagar el televisor directamente. Abre el menú de energía del sistema y pulsa «Apagar» (`GLOBAL_ACTION_DPAD_CENTER`, Android 13 o posterior) mientras un video tapa la pantalla.
- **Botón de encendido:** no llega a las apps. NOVA X TV nota que la pantalla se apagó, la vuelve a prender, muestra la animación y apaga del todo. No actúa en los primeros 90 segundos ni dos veces en 40 segundos. Cualquier otra cosa que mande el televisor a reposo (por ejemplo HDMI-CEC) también lo apagará.
- **Cerrar apps:** Android 14 no deja que una app cierre a otras. «Cerrar una app» abre la ficha donde está «Forzar detención».
- **Privacidad:** el servicio de accesibilidad atiende los botones del control y sabe qué app está al frente (solo su nombre, en memoria). No lee el contenido de la pantalla ni guarda lo que se pulsa.

## Compilar

Sin Gradle. Hace falta un JDK, las *build-tools* de Android que incluyan `dx` (por ejemplo la 30), un `android.jar` (API 29) y **tu propia llave** de firma.

```powershell
.\herramientas\compilar.ps1 -BuildTools C:\Android\build-tools\30.0.3 -AndroidJar C:\Android\platforms\android-29\android.jar -Llave C:\llaves\mi.keystore -Alias mialias
```

El resultado queda en `build\NOVAX-TV.apk`. Un APK firmado con otra llave no se instala encima del publicado: primero hay que desinstalarlo.

## Carpetas

| Carpeta | Contenido |
|---|---|
| `app/` | Código de la app (Java, recursos y la página del inicio) |
| `apk/` | Instalador listo |
| `animaciones/` | Fuentes de la intro y del apagado (se dibujan con código y se unen con `ffmpeg`) |
| `herramientas/` | Compilar y restaurar |

## Estado

La versión **3.5** es la 3.4 que se usa en el televisor, sin los registros de prueba. La 3.5 todavía no se ha probado en el televisor.

## Créditos y avisos

- Datos y escudos del partido: se consultan en el momento a ESPN; no se incluyen en este repositorio.
- La nave del apagado es un dibujo propio **inspirado** en la primera nave de *No Man's Sky*.
- Proyecto personal, sin relación con Challenger, Google, Nintendo, Hello Games, ESPN ni las apps que aparecen. Las marcas son de sus dueños.

Licencia [MIT](LICENSE).

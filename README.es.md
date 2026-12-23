<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="brand/lockup-horizontal-color-dark.svg">
    <img src="brand/lockup-horizontal-color.svg" height="84" alt="Material Island">
  </picture>
</p>

<p align="center">
  <b>Isla dinámica para Android con el estilo del Pixel.</b><br>
  Colores Material You y formas y muelles de Material 3 Expressive alrededor de la cámara.
</p>

<p align="center">
  <a href="https://github.com/JotnarDev/material-island/releases/latest"><img alt="Última versión" src="https://img.shields.io/github/v/release/JotnarDev/material-island?color=1A73E8"></a>
  <a href="https://github.com/JotnarDev/material-island/releases"><img alt="Descargas" src="https://img.shields.io/github/downloads/JotnarDev/material-island/total?color=3DDC84"></a>
  <a href="https://jotnardev.github.io/material-island/"><img alt="Web" src="https://img.shields.io/badge/Web-jotnardev.github.io-0B57D0"></a>
  <a href="https://github.com/JotnarDev/material-island/stargazers"><img alt="Estrellas" src="https://img.shields.io/github/stars/JotnarDev/material-island?color=FFC21A"></a>
  <a href="https://github.com/JotnarDev/material-island/issues"><img alt="Issues" src="https://img.shields.io/github/issues/JotnarDev/material-island"></a>
  <img alt="Android 12+" src="https://img.shields.io/badge/Android-12%2B-3DDC84?logo=android&logoColor=white">
  <a href="LICENSE"><img alt="Licencia MIT" src="https://img.shields.io/badge/license-MIT-0B57D0"></a>
</p>

<p align="center">
  <img src="docs/gifs/hero.gif" width="480" alt="Tarjeta de música, una llamada entrante y la animación de gota líquida en la isla">
</p>

<p align="center">
  <a href="https://github.com/JotnarDev/material-island/releases/latest"><img alt="Descargar APK" width="452" align="middle" src="https://img.shields.io/github/v/release/JotnarDev/material-island?style=for-the-badge&label=Descargar%20APK&logo=android&logoColor=white&color=1A73E8"></a>
  <a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/JotnarDev/material-island"><img alt="Get it on Obtainium" height="90" align="middle" src="https://raw.githubusercontent.com/ImranR98/Obtainium/main/assets/graphics/badge_obtainium.png"></a>
  <br>
  <sub>Android 12+ · ~5 MB · sin cuenta · se actualiza sola desde GitHub</sub>
</p>

<p align="center">
  <img alt="Google Play (coming soon)" height="90" src="docs/badges/google-play-soon.png">
  <img alt="F-Droid (coming soon)" height="90" src="docs/badges/f-droid-soon.png">
  <br>
  <sub><b>Coming soon</b> to Google Play and F-Droid</sub>
</p>

<p align="center">Si te gusta, una ⭐ ayuda a que más gente la encuentre.</p>

<p align="center">🇬🇧 <a href="README.md">English version</a></p>

---

Material Island convierte el hueco de la cámara en una superficie viva para lo que pasa en tu teléfono: música,
llamadas, temporizadores, navegación, descargas, carga, códigos de verificación, chats sin leer y, con **At a glance**,
clima, marcadores y bolsa. Funciona en cualquier Android 12 o superior, también en Xiaomi, Redmi y POCO.

## ¿Por qué estos permisos?

- **Acceso a notificaciones** lee tus notificaciones, mensajes incluidos, para mostrarlas en la isla y responderlas. No se guarda ni se envía nada.
- **Servicio de accesibilidad** solo sirve para dibujar la isla sobre la barra de estado y saber qué app está delante (para ocultar la música si su app está abierta). Nunca lee lo que hay en tu pantalla.
- **Cámara, solo para el espejo opcional.** Se pide la primera vez que abres el acceso *Espejo*. Es una vista previa de la cámara delantera: no se graba ni se guarda nada.
- **ADB y Shizuku son opcionales.** Solo evitan la pantalla de "ajustes restringidos" de Android y activan extras como *La isla primero* u ocultar los iconos de notificaciones de Android. Con [Shizuku](https://shizuku.rikka.app/) la app lo hace sola, sin ordenador.
- **Puedes comprobarlo.** El código es abierto: mira las [notas técnicas](#notas-técnicas) y [`service/`](app/src/main/java/dev/jotnar/materialisland/service/).

## En movimiento

<table>
  <tr>
    <td width="50%" valign="top"><b>Música en tres pasos</b><br>Píldora, tarjeta y carátula grande con los controles sobre un desenfoque progresivo.<br><br><img src="docs/gifs/music.gif" alt="Music: compact pill, card and full album art with blurred controls"></td>
    <td width="50%" valign="top"><b>Gota líquida</b> (cámara lenta)<br>Estilo de apertura opcional: una gota se estira desde la cámara, se suelta y se abre.<br><br><img src="docs/gifs/liquid-drop.gif" alt="Liquid drop open animation in slow motion"></td>
  </tr>
  <tr>
    <td valign="top"><b>Carga</b><br>Anillo ondulado, porcentaje que sube y un barrido de luz. Al tocarla: tiempo hasta el 100 %, velocidad, cable o inalámbrica, vatios y temperatura.<br><br><img src="docs/gifs/charging.gif" alt="Charging pill and detail card"></td>
    <td valign="top"><b>Accesos desde la cámara</b><br>Toca la cámara en reposo y sale una tarjeta con los accesos que elijas.<br><br><img src="docs/gifs/shortcuts.gif" alt="Shortcuts card opened from the camera"></td>
  </tr>
  <tr>
    <td valign="top"><b>Llamadas</b><br>Contesta desde la isla y el tiempo de llamada queda en una píldora compacta.<br><br><img src="docs/gifs/call.gif" alt="Incoming call answered from the island"></td>
    <td valign="top"><b>Mensajes</b><br>Un banner con responder y marcar como leído que vuelve a la cámara.<br><br><img src="docs/gifs/message.gif" alt="Message banner"></td>
  </tr>
  <tr>
    <td valign="top"><b>Brillo de la linterna</b><br>Con la linterna encendida, desliza de lado sobre su píldora para bajar o subir el brillo, y apágala desde la tarjeta.<br><br><img src="docs/gifs/flashlight.gif" alt="Píldora de la linterna: deslizar cambia el brillo y la tarjeta la apaga"></td>
    <td valign="top"><b>Todas tus actividades, a un deslizamiento</b><br>Una llamada perdida, un temporizador y tu música a la vez: desliza la tarjeta abierta para pasar de una a otra, con puntos de página.<br><br><img src="docs/gifs/activities.gif" alt="Tarjetas de llamada perdida, música y temporizador con puntos de página"></td>
  </tr>
  <tr>
    <td colspan="2" valign="top"><b>Gestos de música</b><br>En la isla pequeña: desliza a la derecha para la siguiente canción, a la izquierda para volver al principio o a la anterior, y hacia arriba para pausar o reproducir.<br><br><img src="docs/gifs/music-gestures.gif" width="480" alt="Deslizar la píldora de música: siguiente, anterior, pausa y reproducir"></td>
  </tr>
</table>

## Capturas

<table>
  <tr>
    <td width="50%"><img src="docs/screens/ride-expanded.png" alt="Tarjeta de viaje con etapas, conductor y matrícula"></td>
    <td width="50%"><img src="docs/screens/delivery-expanded.png" alt="Tarjeta de pedido de comida con etapas"></td>
  </tr>
  <tr>
    <td><img src="docs/screens/buds-expanded.png" alt="Batería de los audífonos: izquierdo, derecho y estuche"></td>
    <td><img src="docs/screens/speaker-expanded.png" alt="Parlante Bluetooth con su batería"></td>
  </tr>
  <tr>
    <td><img src="docs/screens/privacy-expanded.png" alt="Cámara y micrófono en uso"></td>
    <td><img src="docs/screens/liquid-bar.png" alt="Barra líquida en reposo y recogida en la cámara con la isla debajo"></td>
  </tr>
  <tr>
    <td><img src="docs/screens/torch-expanded.png" alt="Tarjeta de la linterna con su brillo y el botón Apagar"></td>
    <td><img src="docs/screens/missed-expanded.png" alt="Llamada perdida con Devolver llamada y Mensaje"></td>
  </tr>
  <tr>
    <td><img src="docs/screens/mirror-pov.png" alt="Tarjeta del espejo con el aro de luz encendido (foto de stock en lugar de la cámara)"></td>
    <td valign="middle"><b>Espejo con aro de luz</b><br>Un acceso opcional de la cámara abre la cámara delantera en una tarjeta que sale de ella. El aro de luz pone el borde en blanco cálido y la pantalla al brillo máximo. Se cierra deslizando hacia arriba, tocando fuera o con la ✕, y también se cierra sola tras un minuto sin tocarla.<br><br><sub>Aquí la vista previa es una foto de stock (<a href="https://www.magnific.com/free-photo/happy-optimistic-woman-with-two-hair-buns-dressed-jacket-enjoys-free-time-walking-city-holds-bottle-detox-drink_20744480.htm">Image by freepik</a>); en el teléfono es tu cámara delantera. No se graba ni se guarda nada.</sub></td>
  </tr>
  <tr>
    <td><img src="docs/screens/music-expanded.png" alt="Tarjeta de música"></td>
    <td><img src="docs/screens/call-expanded.png" alt="Llamada entrante"></td>
  </tr>
</table>

<sub>Todas las capturas usan las actividades de prueba de la app.</sub>

## Qué hace

| Tipo | Compacta | Expandida |
|---|---|---|
| Música | Carátula con forma de galleta que gira + ecualizador | Carátula que cambia de forma al pausar, barra ondulada con arrastre, botón play que cambia de forma |
| Llamadas | Icono verde que late + "Entrante" o cronómetro | Contestar / rechazar / colgar al estilo del marcador del Pixel |
| Temporizadores | Cuenta atrás en vivo | Número grande + acciones del Reloj |
| Navegación | Flecha de giro + distancia | Instrucción, llegada, salir |
| Descargas / Live Updates | Anillo de progreso | Barra ondulada + acciones |
| Mensajes | — | Aviso con respuesta rápida desde la isla |
| Códigos (OTP) | Píldora ancha con el código; tocar = copiar | — |
| Carga | Anillo ondulado con el porcentaje subiendo | Tiempo hasta el 100 %, normal o rápida, cable o inalámbrica, vatios, temperatura |
| At a glance | Clima, próximo evento, marcador en vivo o número de alertas junto a la cámara; desliza para cambiar | Clima con las próximas horas, próximo evento de Google Calendar con botón para unirte, marcadores en vivo, alertas |
| Viajes y pedidos | Vehículo y hora de llegada | Ruta por etapas, conductor y matrícula (Uber, DiDi, Rappi, DoorDash, Amazon…) |
| Bluetooth | Aparato y batería | Audífonos, auriculares, parlante o laptop animados, con izquierdo, derecho y estuche |
| Privacidad | Punto verde mientras se usa la cámara o el micrófono | Qué sensor y qué app estaba abierta |
| Llamadas perdidas | Icono rojo con un contador hasta que las borres | Quién llamó, con Devolver llamada y Mensaje |
| Espejo | Acceso de la cámara en reposo (opcional) | Cámara delantera en una tarjeta, con aro de luz |
| Linterna | Píldora ámbar con un medidor de brillo; desliza de lado para cambiarlo (teléfonos con flash regulable, como los Pixel) | Brillo y botón Apagar |
| Sistema | Batería baja, modo de sonido, avión, auriculares con cable | — |

Además: burbujas de mensajes sin leer a la izquierda de la isla (tocar = leer/responder en la isla, mantener = abrir la app), segunda actividad como burbuja al lado (tócala para cambiar; con la tarjeta abierta, desliza de lado para recorrerlas todas, con puntos de página), gestos de música en la isla pequeña (derecha = siguiente, izquierda = principio o anterior, arriba = pausa), gestos configurables,
gestos sobre la cámara en reposo (linterna, captura, espejo con aro de luz…), se oculta en horizontal / pantalla completa,
reglas por app (siempre, solo desbloqueado, solo con auriculares, sin contenido al bloquear o nunca), tiene un informe de errores para tus issues (**About → Copiar informe**, sin contenido de mensajes), funciona con TalkBack, respeta No molestar y vibra con las primitivas hápticas del Pixel.

Tres estilos de apertura: *Estirar* (el agujero de la cámara se estira en una píldora), *Gota líquida* y *Barra líquida*
(una barra negra de borde a borde con hora, batería, señal y lo que elijas —velocidad de red, temperatura, RAM…— que se recoge
en la cámara cuando pasa algo). La app está en inglés, español y portugués de Brasil (sigue el idioma del teléfono o se elige solo para la app) y trae
una guía de configuración paso a paso al abrirla por primera vez.

## Mapa del código

```
app/src/main/java/dev/jotnar/materialisland/
├── data/IslandSettings.kt     ← TODA la configuración (valores por defecto aquí)
├── model/IslandItem.kt        ← Tipos de actividad y su prioridad (Kind)
├── core/
│   ├── IslandStore.kt         ← Fuente de verdad: actividades en curso + cola de avisos
│   ├── NotificationParser.kt  ← Notificación → actividad (añade reglas nuevas aquí)
│   ├── MediaMonitor.kt        ← Sesiones de música, color de la carátula
│   ├── SystemEventMonitor.kt  ← Carga, Bluetooth, timbre…
│   ├── Actions.kt             ← Abrir apps, linterna, hápticos
│   └── Demo.kt                ← Actividades de prueba
├── overlay/
│   ├── IslandView.kt          ← LA ISLA: modos, tamaños, colores, tarjetas por tipo
│   ├── Components.kt          ← Barra ondulada, carátula con forma, ecualizador, iconos
│   ├── IslandOverlay.kt       ← Ventana, zona táctil, gestos, expandir/contraer
│   └── Geometry.kt            ← Busca el agujero de la cámara
├── service/                   ← Servicio de accesibilidad (ventana) y de notificaciones
└── ui/                        ← App de ajustes (Material 3 Expressive)
```

### Recetas rápidas

- **Cambiar un valor por defecto**: `data/IslandSettings.kt`.
- **Nuevo tipo de actividad**: añade un valor a `Kind` (`model/IslandItem.kt`), detéctalo en
  `NotificationParser.parse`, y píntalo en `CompactLeft`/`CompactRight`/`Card` de `IslandView.kt`.
- **Cambiar la animación**: `IslandBody` en `IslandView.kt` (`sizeSpec`, `transitionSpec`).
- **Otra forma para la carátula**: `artMorph` en `Components.kt` (cualquier `MaterialShapes.*`).
- **Colores**: función `palette()` en `IslandView.kt`.

La configuración también se puede copiar como JSON desde *Copia de seguridad*, editarla y pegarla.

## Descargar

Descarga `material-island-<versión>.apk` desde la [última release](https://github.com/JotnarDev/material-island/releases/latest)
e instálala. En Android 13+, si no deja activar la accesibilidad: **Ajustes → Apps → Material Island → ⋮ →
Permitir ajustes restringidos**, toca **Desbloquear con Shizuku** en la tarjeta roja si usas
[Shizuku](https://shizuku.rikka.app/), o usa los comandos ADB de abajo.

### Xiaomi, Redmi y POCO (HyperOS / MIUI)

1. **Ajustes restringidos.** Si el interruptor de accesibilidad sale gris, intenta activarlo una vez. Después ve a
   **Ajustes → Apps → Administrar apps → Material Island → ⋮ → Permitir ajustes restringidos** y vuelve a activarlo.
2. **Accesibilidad:** está en **Ajustes → Ajustes adicionales → Accesibilidad → Apps descargadas**.
3. **Inicio automático:** actívalo en la info de la app. Si no, HyperOS cierra la isla al rato.
4. **Ahorro de batería:** ponlo en **Sin restricciones**, en la misma pantalla.
5. **ADB en Xiaomi:** para usar los comandos de abajo, activa **Opciones de desarrollador → Depuración USB (ajustes de
   seguridad)**. Pide iniciar sesión con la cuenta Mi y tener una SIM puesta.

La app muestra un aviso con accesos directos cuando detecta estos bloqueos.

## Compilar e instalar

Requisitos: JDK 17, Android SDK con la plataforma `android-37.2`.

Hay dos versiones:

- **foss** es la de GitHub. No tiene anuncios ni librerías de Google y se actualiza sola desde las releases de GitHub.
- **play** es para Google Play. Muestra anuncios solo en las pantallas de ajustes (nunca en la isla) y la actualiza Play.

```bash
./gradlew assembleFossRelease
adb install -r app/build/outputs/apk/foss/release/app-foss-release.apk
```

Con [Shizuku](https://shizuku.rikka.app/) no hace falta ordenador: la app lo ofrece en la tarjeta de "ajustes
restringidos" (**Desbloquear con Shizuku**), en **Comportamiento → Conceder con Shizuku** (*La isla primero*) y en
**Actividades → Ocultar los iconos de notificaciones de Android**. Shizuku pierde el acceso al reiniciar el teléfono:
después de reiniciar, inicia Shizuku y abre Material Island una vez para volver a ocultarlos.

#### Iniciar Shizuku después de reiniciar

Shizuku se detiene cada vez que reinicias el teléfono. Vuelve a iniciarlo y abre Material Island una vez para que oculte los iconos.

**Desde el teléfono (se empareja una sola vez, Android 11+, necesita Wi-Fi):**

1. Ve a **Ajustes → Sistema → Opciones para desarrolladores → Depuración inalámbrica**, actívala y toca
   **Vincular dispositivo con código de vinculación**.
2. Sin cerrar esa pantalla, abre Shizuku y toca **Emparejar**. Escribe el código de 6 cifras en la notificación de Shizuku.
3. Desde entonces, después de cada reinicio: abre Shizuku, toca **Iniciar** y luego abre Material Island.

Si Shizuku dice *"Please go through the pairing step first"*, nunca se emparejó en este teléfono (por ejemplo,
porque la primera vez se inició desde un ordenador). Haz los pasos 1 y 2 una vez, o inícialo desde un ordenador.

**Desde un ordenador (con la depuración USB activada):**

```bash
adb shell "$(adb shell pm path moe.shizuku.privileged.api | sed 's/^package://; s/base\.apk$//')lib/arm64/libshizuku.so"
```

Debe terminar con `shizuku_starter exit with 0`. Después abre Material Island una vez.

Permisos por ADB (evita los pasos manuales y el aviso de "ajuste restringido"):

```bash
P=dev.jotnar.materialisland
adb shell cmd notification allow_listener $P/$P.service.IslandNotificationListener
adb shell settings put secure enabled_accessibility_services $P/$P.service.IslandAccessibilityService
adb shell dumpsys deviceidle whitelist +$P
adb shell pm grant $P android.permission.BLUETOOTH_CONNECT
adb shell appops set $P RECEIVE_SENSITIVE_NOTIFICATIONS allow   # códigos OTP en Android 15+
adb shell pm grant $P android.permission.WRITE_SECURE_SETTINGS     # "La isla es la principal"
```

Ocultar los iconos de notificaciones de Android en la barra (las burbujas los reemplazan; se reinicia al reiniciar el teléfono):

```bash
adb shell cmd statusbar send-disable-flag notification-icons   # "none" para volver a mostrarlos
```

> Ojo: `settings put … enabled_accessibility_services` reemplaza la lista. Si tienes otros
> servicios de accesibilidad activos, añádelos separados por `:`.

## Privacidad e internet

- La isla en sí nunca usa internet, nunca te rastrea y nunca muestra anuncios. No hay cuenta ni analíticas.
- **En la pantalla de bloqueo** se ocultan el texto de los mensajes, los remitentes, los códigos y los eventos del calendario, y no puedes responder sin desbloquear. Puedes elegir ver el contenido en **Comportamiento**.
- **At a glance** es lo único que usa internet, y solo si lo activas: clima de Open-Meteo y marcadores de ESPN. El calendario se lee en el teléfono y nunca sale de él. Sin conexión, solo el clima y los marcadores se pausan.
- La app puede mirar en GitHub si hay versión nueva al abrirla. Se puede apagar en **About**.
- En Pixel, un botón en los ajustes de At a glance te lleva al ajuste del launcher para encender o apagar el At a glance de Google.

## Notas técnicas

- La ventana es `TYPE_ACCESSIBILITY_OVERLAY`: se dibuja sobre la barra de estado sin el permiso
  de "mostrar sobre otras apps".
- Solo el rectángulo de la isla recibe toques (`OnComputeInternalInsetsListener`). Esa API oculta
  está limitada a targetSdk ≤ 30; se desbloquea con
  [HiddenApiBypass](https://github.com/LSPosed/AndroidHiddenApiBypass).
- En reposo no hay animaciones vivas: 0 frames por segundo.

## Identidad

Logo "Split": la isla y el punto de la cámara separándose, el mismo gesto de la burbuja secundaria.
Archivos y guía de uso en [`brand/`](brand/).

## Contribuir

Se agradecen los reportes de errores, las ideas y los pull requests. Empieza por [CONTRIBUTING.md](CONTRIBUTING.md) y los
[good first issues](https://github.com/JotnarDev/material-island/labels/good%20first%20issue). El
[mapa del código](#mapa-del-código) y sus recetas rápidas indican dónde está cada parte.

## Apoya el proyecto

Todas las funciones son gratis y la isla nunca mostrará anuncios. La meta ahora es pagar la cuota de desarrollador de
Google Play para que Material Island se pueda instalar y actualizar desde Play Store. Si algún día se añaden anuncios
para financiar el desarrollo, solo saldrán en las pantallas de ajustes, nunca en la isla.

Formas de ayudar:

- Dale una **estrella** al repo y compártelo.
- **Reporta errores** con el modelo de tu teléfono. Cada dispositivo nuevo ayuda.
- **Invítame a un café** en [Ko-fi](https://ko-fi.com/jotnardev).

<p><a href="https://ko-fi.com/jotnardev"><img alt="Apoyar en Ko-fi" height="40" src="https://img.shields.io/badge/Ko--fi-Support-FF5E5B?style=for-the-badge&logo=ko-fi&logoColor=white"></a></p>

## Créditos (ideas, código propio)

- [Expressive Cutout](https://github.com/EvanKoe/expressive-cutout): ventana de accesibilidad, zona táctil, estilo Expressive
- [Dynamic Island for Android](https://github.com/ajitpal/dynamic-island-android): lectura de notificaciones
- [LiveBridge](https://github.com/appsfolder/livebridge): detección de códigos de verificación
- [OmniLand](https://github.com/andrasulthan-alt/OmniLand): burbuja secundaria, eventos del sistema, gestos en reposo
- [SmartIsland](https://github.com/agupta07505/SmartIsland): respuesta rápida, tarjetas expandidas

## Licencia

[MIT](LICENSE) © JotnarDev

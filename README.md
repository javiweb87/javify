# Javify 🎧

App Android de uso personal para escuchar música sin anuncios: radios de todo tipo y
listas de YouTube.

## Qué hace
- **Radios por secciones** (España, lofi, rock, techno, dance de los 90…), con buscador y filtro
  por país. Salen de [Radio Browser](https://www.radio-browser.info), un directorio libre, y de SomaFM.
- **Mis listas**: importa listas públicas u ocultas de YouTube pegando el enlace o con
  Compartir › Javify. Sin iniciar sesión.
- Favoritas, recientes, alarma, temporizador de apagado, Chromecast y Android Auto.
- Suena en segundo plano, con controles en la notificación y la pantalla de bloqueo.

Javify no tiene relación con YouTube ni con Google. Reproducir YouTube fuera de su app puede
incumplir sus condiciones de uso, y puede dejar de funcionar cuando YouTube cambie algo.

## Descargar
El APK de cada versión está en [Releases](https://github.com/javiweb87/javify/releases).

## Compilar
Hace falta JDK 21 y el SDK de Android (API 35):

```
./gradlew assembleDebug
```

El APK queda en `app/build/outputs/apk/debug/`. La versión `release` se firma con una clave
que no está en este repositorio; para usar la tuya, indica su `keystore.properties` en la
variable de entorno `JAVIFY_SIGNING`.

## Tecnología
Kotlin, Jetpack Compose (Material 3), AndroidX Media3, Coil y
[NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor) (GPLv3).
Desde Android 8.0.

## Licencia
[GNU GPL v3](LICENSE) o posterior.

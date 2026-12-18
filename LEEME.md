# Mouse Remoto 🖱️📱 — controla tu PC desde el celular

Dos formas de conexión en la misma app:

| Modo | ¿Necesita programa en la PC? | Ventajas | Requisitos |
|---|---|---|---|
| **📶 Wi‑Fi** | Sí: `servidor-PC` | Funciona en casi cualquier celular, escribe tildes y ñ, menos retraso | Misma red Wi‑Fi (o PC conectada al hotspot del celular) |
| **🔵 Bluetooth** | **No** | El celular se vuelve un mouse/teclado Bluetooth de verdad | Android 9+, PC con Bluetooth, marca que no bloquee el perfil HID |

## Controles
- **Touchpad**: 1 dedo mueve · toque = clic izquierdo · toque con 2 dedos = clic derecho · 2 dedos arrastrando = scroll · mantener pulsado y arrastrar = seleccionar/arrastrar.
- **IZQUIERDO / DERECHO**: mantener presionado sirve para arrastrar.
- **Presentaciones**: ◀ ▶ (diapositiva anterior/siguiente), F5 (desde el inicio), ⇧F5 (desde la actual), ESC.
- **Teclado**: escribe el texto y toca *Enviar*; ⏎ Enter, ⌫ borrar.
- **Velocidad** del puntero ajustable.

---

## 1. Obtener el APK (elige una opción)

### Opción A — GitHub (gratis, sin instalar nada)
1. En github.com crea un repositorio nuevo (por ejemplo `MouseRemoto`).
2. *Add file › Upload files* y arrastra **todo el contenido** de esta carpeta (incluida la carpeta oculta `.github`). 
   Si el navegador no sube `.github`, crea a mano el archivo `.github/workflows/compilar-apk.yml` y pega su contenido.
3. Ve a la pestaña **Actions**: se compila solo (≈4 min).
4. Entra a la ejecución terminada ✅ y descarga **MouseRemoto-APK** (viene en .zip; dentro está `MouseRemoto.apk`).

### Opción B — Android Studio
1. *File › Open* y elige esta carpeta. Acepta sincronizar Gradle (descarga lo necesario).
2. *Build › Build App Bundle(s)/APK(s) › Build APK(s)*.
3. El APK queda en `app/build/outputs/apk/`.

Instala el APK en el celular (permite “instalar apps de origen desconocido”).

---

## 2. Usar en modo Wi‑Fi
1. En la PC (Windows): abre `servidor-PC/INICIAR_SERVIDOR.bat`. 
   La primera vez instala lo necesario. Si Windows pregunta por el **Firewall**, pulsa **Permitir** (redes privadas y públicas).
2. La ventana muestra la **IP** y un **PIN** de 4 dígitos (el PIN no cambia entre usos).
3. En la app: **📶 Wi‑Fi › 🔗 Conectar** → elige tu PC → escribe el PIN.
4. Las siguientes veces se reconecta sola al abrir la app (si el servidor está abierto).

> Red del colegio: algunas redes institucionales bloquean la comunicación entre equipos. Si no aparece la PC, activa el **hotspot del celular** y conecta la PC a él: funciona igual.

## 3. Usar en modo Bluetooth (sin programa en la PC)
1. En la app: **🔵 Bluetooth** (acepta los permisos).
2. **🔗 Conectar › Hacer visible este celular**.
3. En la PC: *Configuración › Bluetooth y dispositivos › Agregar dispositivo › Bluetooth* y elige tu celular. Acepta el código en ambos.
4. Listo: la PC lo reconoce como mouse y teclado. Las siguientes veces: **🔗 Conectar** y elige la PC de la lista.

> **¿La PC te reconoce como “celular” y no como mouse?** En la app: 🔗 Conectar › “La PC me reconoce como celular”. Hay que quitar el emparejamiento en ambos lados y volver a emparejar **con la app abierta en modo Bluetooth**; así Windows lo instala como mouse (aparece en *Mouse, teclado y lápiz*). El ícono lo decide Android y puede seguir siendo de celular, pero funciona como mouse real. Mientras se usa, el celular se anuncia como **“Mouse Remoto”** y al salir recupera su nombre. 
> En 🔗 Conectar puedes elegir **Solo mouse** o **Mouse + teclado** (al cambiar, vuelve a emparejar).

> Si aparece “Tu celular no permite el modo mouse Bluetooth (HID)”, tu marca lo bloqueó: usa Wi‑Fi. 
> En Bluetooth el texto se escribe como teclado inglés: las tildes y la ñ se quitan (á→a, ñ→n) y algunos signos pueden salir distintos si la PC usa teclado en español. Letras, números, espacio y Enter funcionan siempre.

---

## Estructura
```
app/                     ← código de la app (Kotlin)
  MainActivity.kt        pantalla, botones, conexión
  TouchpadView.kt        gestos del touchpad
  WifiController.kt      envío por red (UDP, puerto 5005)
  BtHidController.kt     modo mouse/teclado Bluetooth (HID)
  HidDescriptor.kt       descriptor HID y tabla de teclas
servidor-PC/
  servidor_mouse.py      receptor para la PC (Windows, Mac o Linux)
  INICIAR_SERVIDOR.bat   lanzador de doble clic para Windows
.github/workflows/       compilación automática del APK en GitHub
```

En Mac/Linux: `python3 -m pip install pynput` y luego `python3 servidor_mouse.py` 
(en Mac hay que dar permiso de *Accesibilidad* a la Terminal).

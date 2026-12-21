# Zyra

Isla flotante para HyperOS (Android 12+). Muestra mensajes, música, temporizadores, llamadas y descargas
en una isla alrededor de la cámara, con animaciones. No necesita root.

## Compilar sin PC (desde el móvil)

1. Crea un repositorio en GitHub y sube todo el contenido de esta carpeta (incluida `.github`).
2. Entra en la pestaña **Actions** → **Compilar APK** → **Run workflow**.
3. Al terminar, descarga el artefacto `zyra-apk` (contiene `app-debug.apk`) e instálalo.

Si la compilación falla, abre el paso "Compilar" en Actions y copia el error.

## Primer uso

1. Abre la app y concede, en orden: mostrar sobre otras apps, acceso a notificaciones y batería sin restricciones.
2. Si el acceso a notificaciones sale en gris: Info de la app → menú ⋮ → **Permitir ajustes restringidos**.
3. En Xiaomi activa también **Autoinicio** y **Mostrar ventanas emergentes en segundo plano** (Info de la app → Otros permisos),
   y bloquea la app en recientes.
4. Pulsa **Probar la isla**.

## Qué hace

- Mensajes (WhatsApp y cualquier otra app): se expanden como en iOS con foto, nombre y texto, y vuelven a compacto a los 5 s.
  Toca para abrir el chat; desliza hacia arriba para descartar.
- Música: carátula y ecualizador animado.
- Temporizadores y cronómetros: cuenta en vivo. Llamadas: duración en verde.
- Descargas (Chrome, gestor de descargas, instalaciones): anillo de progreso.
- Dos actividades a la vez: la principal queda sobre la cámara y la segunda sale como burbuja a la derecha.
- Horizontal: la isla se reduce y se coloca arriba; hay un interruptor para ocultarla en horizontal.

## Límites conocidos

- Las notificaciones "en curso" de otras apps (descarga de Chrome, temporizador del reloj, llamadas, música) **no se pueden quitar**
  desde una app normal; la isla las muestra, pero la original se queda en la barra. Los mensajes sí se retiran.
- La isla nativa de Xiaomi no se puede desactivar desde aquí. Para evitar duplicados, desactiva esas apps en
  Ajustes → Notificaciones → Super Isla.
- No incluye respuesta rápida desde la isla ni detección automática de juegos.
- Esta primera versión se escribió sin poder compilarla ni probarla en un teléfono: puede necesitar ajustes.

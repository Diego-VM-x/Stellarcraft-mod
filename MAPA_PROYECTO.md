# MAPA DEL PROYECTO CieloReal (Fabric Minecraft 1.20.1)

> Este archivo es una guía de referencia para futuras IAs y desarrolladores. Describe cómo funciona el mod, dónde vive cada responsabilidad y qué tocar para cada tipo de cambio. No sustituye la lectura del código fuente, pero evita tener que escanear todo el proyecto de cero.

---

## 1. Visión general

**CieloReal** es un mod de astronomía para Minecraft 1.20.1 (Fabric) que reemplaza el cielo del Overworld por una esfera celeste realista con estrellas, nebulosas, la Vía Láctea, el Sol, la Luna y los planetas (efemérides JPL DE440s). Incluye un telescopio ensamblable por bloques (trípode + montura + tubo + diagonal + ocular), una tablet GoTo (estilo Celestron NexStar) para apuntar a objetos, y un planisferio (Carta Celeste).

**Paquetes principales:**
- `com.norelys.cieloreal.astronomy` — efemérides, catálogos, fotometría, coordenadas (capa pura, sin Minecraft).
- `com.norelys.cieloreal.client` — renderizado OpenGL, HUD, pantallas (GUI), control del telescopio.
- `com.norelys.cieloreal.block` — bloques del telescopio y su entidad de bloque (estado del montaje, GoTo, seguimiento).
- `com.norelys.cieloreal.item` — objetos (trípode, piezas, oculares, tablet, carta celeste).
- `com.norelys.cieloreal.mixin` — mixins que inyectan comportamiento en Minecraft (render cielo, ratón, fog).
- `com.norelys.cieloreal.stellarium` — renderizador de tiles del planisferio y matemáticas celestes.

---

## 2. Archivos fuente por responsabilidad

### 2.1 Capa de astronomía (`astronomy/`)

| Archivo | Clase / Responsabilidad |
|---|---|
| `Astro.java` | Utilidades matemáticas: conversiones RA/Dec ↔ horizonte, vectores, normalización de ángulos, proyección galáctica ↔ ecuatorial. Sin dependencias de Minecraft. |
| `ObserverSite.java` | Sitio de observación: latitud, longitud, altitud, nombre, país, estado. |
| `TimeUtil.java` | Conversión de tiempo: JD, GMST, alt/az. |
| `SpkFile.java` | Lector del archivo de efemérides JPL SPK (DE440s.bsp): posición de cuerpos del sistema solar. |
| `SkyModel.java` | Rango de fechas válidas del modelo celeste (instante mínimo/máximo). |
| `SkySnapshot.java` | Instantánea del cielo en un instante dado: posiciones del Sol, Luna, planetas, matriz de transformación ecuatorial→horizonte. |
| `SolarSystem.java` | Efemérides topocentricas de Sol, Luna, planetas y Plutón desde DE440s. Calcula RA/Dec, alt/az, distancia, magnitud, fase, inclinación de anillos de Saturno, vector hacia el Sol. |
| `SolarBody.java` | Datos de un cuerpo solar en un instante: id, nombre, tipo (sun/moon/planet/dwarf), RA/Dec, alt/az, radio angular, distancia, iluminación, ángulo de fase, vector hacia el Sol. |
| `StarCatalog.java` | Catálogo de estrellas (HYG-like): posición J2000, movimiento propio, magnitud, espectro, constelación, distancia. |
| `DeepSkyCatalog.java` | Catálogo de objetos de cielo profundo (DSO): nebulosas, galaxias, cúmulos. Posición, magnitud, tamaño angular, posición de ángulo, tipo. Incluye deduplicación espacial para evitar solapamientos (p. ej. M42/M43 en Orión). |
| `ConstellationCatalog.java` | Catálogo de constelaciones: líneas entre estrellas, nombres en ES/EN. |
| `LocationCatalog.java` | Catálogos de sitios de observación predefinidos y normalización de texto para búsqueda. |
| `SkyCache.java` | Caché de instancias de SkySnapshot por (instante, sitio). Evita recalcular efemérides cada frame. |
| `SkyPhotometry.java` | Fotometría del cielo: brillo del cielo según altitud del Sol/Luna, magnitud límite, extinción atmosférica, visibilidad de estrellas, visibilidad de DSO, tránsito de meteoros. |
| `CatalogText.java` | Nombres localizados de cuerpos y objetos (ES/EN). |
| `CatalogLang.java` | Detección del idioma de Minecraft (es_* vs en_*) y utilidades de localización. |
| `Meteors.java` | Generación de estelas de meteoros (lluvias de estrellas). |

### 2.2 Cliente y renderizado (`client/`)

| Archivo | Clase / Responsabilidad |
|---|---|
| `SkyGL.java` | **Motor OpenGL principal.** Renderiza la esfera celeste: estrellas (modo 5), Vía Láctea (modo 7), DSO (modos 4 y 8), cuerpos del sistema solar como esferas 3D analíticas (modo 3) con fases correctas, anillos de Saturno, lunas galileanas. Usa shaders GLSL 150 incorporados. Maneja batches, VBO, blend modes. |
| `SkyTextures.java` | Carga y gestión de texturas: Sol, Luna, planetas, anillos de Saturno, Vía Láctea, encuestas DSO. |
| `SkyPalette.java` | Colores del cielo: cenit, horizonte, suelo, crepúsculo, brillo lunar, nubes, según el estado de fotometría. |
| `CelestialSkyRenderer.java` | Renderiza tiles del planisferio (carta celeste) después del pase de cielo principal. Capas de sky tiles con textura. |
| `CelestialMath.java` | Conversión ecuatorial → vector de cielo para tiles del planisferio. |
| `SkyTileProvider.java` / `LayeredSkyTileProvider.java` | Proveedor de tiles del cielo para el planisferio (qué tiles son visibles según FOV y posición). |
| `TargetHud.java` | **HUD del ocular:** viñeta circular del ocular, nombre del objeto centrado, tipo, magnitud, distancia, Alt/Az, línea de especificaciones del telescopio (Refractor 70/600 mm, montura, diagonal, ocular, mag límite), línea de controles (T = traqueo, flechas = manual, Shift = salir). |
| `TelescopeControl.java` | Cálculo del frame de seguimiento del telescopio: forward/up en coordenadas horizontales, polo celeste norte como "up" para montura ecuatorial (sin rotación de campo), límites del trípode, sincronización de rotación del jugador y del bloque. |
| `MouseHandlerMixin.java` | **Control de ratón y teclado en el ocular:** consume y descarta el movimiento del ratón (no rota la vista). Modo manual con flechas (arriba/abajo = altitud, izquierda/derecha = azimut). Zoom desactivado (scroll cancelado). Tecla T para alternar traqueo/manual. |
| `CieloRealClient.java` | Entrada del mod en el cliente Fabric: registra keybindings (K=chart, J=catalog, O=config), renderer de entidad de bloque, HUD, tick del cliente, tecla T para traqueo. |
| `SkyHooks.java` | Puntos de entrada compartidos: render del mundo (llama a SkyGL), color de niebla, color de nubes, tick del cliente (reloj del cielo, salida del ocular con Shift, onboarding de ubicación), apertura de pantallas. |
| `ChartMath.java` | Proyecciones: perspectiva (modo 0) para el cielo del mundo y planisferio azimutal equidistante (modo 1) para la carta celeste. Conversión NDC ↔ GUI. |
| `AstronomyZoomController.java` | Control de zoom/FOV del telescopio (FOV aparente del ocular = AFOV / aumento). |
| `SkyConfigScreen.java` | Pantalla de configuración del mod (reloj, ubicación, opciones del cielo, telescopio). |
| `CatalogScreen.java` | Catálogo navegable de estrellas y objetos del cielo profundo. |
| `CelestialChartScreen.java` | Carta celeste / planisferio interactiva. |
| `SkyPicker.java` / `ChartSelection.java` | Selección de objetos en la carta celeste. |
| `GotoTabletScreen.java` | **Tablet GoTo (estilo Celestron):** pestañas Estrellas/Planetas/Cielo Profundo, búsqueda, entrada de coordenadas AR/Dec y Alt/Az, botón GoTo, botón "Observar por el ocular", estado de slewing/tracking. |
| `LocationScreen.java` | Elección de sitio de observación (país/estado/coordenadas manuales). |

### 2.3 Bloques y entidades (`block/`)

| Archivo | Clase / Responsabilidad |
|---|---|
| `TelescopePartBlock.java` | Bloque del telescopio (base, trípodo, tubo). Propiedades: FACING, MOUNT (NONE/ALTAZ/EQ/EQ_GOTO), HAS_TUBE, HAS_DIAGONAL, EYEPIECE (NONE/MM20/MM8). Maneja ensamblaje manual, interacción con tablet GoTo, observar por el ocular (right-click), desmontaje (Shift+click), cierre del bloque. |
| `TelescopeBlockEntity.java` | Entidad de bloque del trípode/montura: yaw (azimut) y pitch (altitud) vivos, estado de slewing/tracking, objetivo (EQ fijo o cuerpo solar), actualización de posición del objetivo desde efemérides, tick del motor de slewing (suave, ~48°/seg), guardado/carga NBT. |
| `TelescopeBlockEntityRenderer.java` | Renderiza el tubo, diagonal y ocular ensamblados, rotados por yaw/pitch vivos. Pivote en la silla de montura. Usa modelo del bloque orientado al Norte. |

### 2.4 Objetos (`item/`)

| Archivo | Responsabilidad |
|---|---|
| `SmallTelescopeItem.java` | Coloca el trípode de 2 bloques en el suelo. Tooltip. |
| `TelescopePieceItem.java` | Piezas individuales: monturas (Altaz, EQ, EQ_GOTO), tubo 70/600, diagonal 90°, oculares 20mm/8mm. Tooltips. |
| `GotoTabletItem.java` | Tablet GoTo: abre la UI GoTabletScreen si hay montura EQ_GOTO. |
| `TelescopePieceItem.java` | (ver arriba) |
| `AstronomicalCatalogItem.java` | Catálogo astronómico (objeto). |
| `CelestialChartItem.java` | Objeto carta celeste. |

### 2.5 Mixins (`mixin/`)

| Archivo | Responsabilidad |
|---|---|
| `GameRendererMixin.java` | Inyección en el renderizador del juego (cielo, niebla). |
| `LevelRendererMixin.java` | Inyección en el renderizador de nivel (llama a SkyHooks.renderWorld). |
| `FogRendererMixin.java` | Color de niebla según el cielo de Cielo Real. |
| `ClientLevelMixin.java` | Tick del nivel cliente. |
| `MouseHandlerMixin.java` | Control de ratón/teclado en el ocular (ver tabla client/). |

### 2.6 Stellarium (`stellarium/`)

| Archivo | Responsabilidad |
|---|---|
| `CelestialSkyRenderer.java` | Render de tiles del cielo (planisferio). |
| `CelestialMath.java` | Matemáticas de conversión de coordenadas celestes. |
| `SkyTileProvider.java` / `LayeredSkyTileProvider.java` | Proveedor de tiles visibles. |

### 2.7 Clase principal (`CieloRealMod.java`)

Registro del mod: bloques, objetos, tipos de entidad de bloque, keybindings, eventos. Lenguaje español por defecto.

---

## 3. Flujo de renderizado del cielo (punto clave para cambios visuales)

1. `LevelRendererMixin` → `SkyHooks.renderWorld()` cada frame.
2. `SkyHooks.renderWorld()` construye el frame forward/up desde la cámara (o del frame de seguimiento del telescopio si está activo), calcula FOV (telescopio: AFOV/M), crea `SkyGL.Options`, llama a `SkyGL.get().render(snap, proj, opt)`.
3. `SkyGL.drawScene()` dibuja en orden:
   - Cúspide del cielo (gradiente, crepúsculo, brillo lunar, nubes).
   - Vía Láctea (modo 7, scotópica).
   - Estrellas (modo 5, pinpoint, brillo por magnitud).
   - DSO (nebulosas/galaxias, modos 4 y 8, con deduplicación espacial).
   - Líneas de constelación (solo carta celeste).
   - Sol, Luna, planetas (modo 3, esferas 3D con fases).
   - Meteoros.
4. `TargetHud.render()` dibuja el HUD del ocular (viñeta, información del objeto, controles).

---

## 4. Flujo de control del telescopio (punto clave para cambios de montura)

1. Jugador hace right-click en telescopio ensamblado → `TelescopePartBlock.use()` → `SkyState.telescopeActive = true`, configura apertura, distancia focal, ocular, diagonal, montura.
2. `MouseHandlerMixin.turnPlayer()` se inyecta cada frame:
   - Cancela el movimiento del ratón (no rota vista).
   - Si tracking activo (GoTo + objetivo): `TelescopeControl.fillTrackingFrame()` centra el objetivo exacto cada frame, compensa rotación terrestre.
   - Si manual: flechas mueven altitud (arriba/abajo) y azimut (izquierda/derecha) proporcional al FOV.
3. `TelescopeBlockEntity.tick()` (lado cliente): motor de slewing suave hacia el objetivo, actualiza targetYaw/targetPitch.
4. `TelescopeBlockEntityRenderer.render()` rota el modelo del tubo según yaw/pitch vivos.
5. `TargetHud.render()` muestra el HUD del ocular con la línea de especificaciones y controles.

---

## 5. Textos de UI y localización

Los textos en español/inglés están hardcodeados en las pantallas Java (no hay archivos .json de lang tradicionales para todo). Archivos clave para editar textos:
- `TargetHud.java` — líneas de especificaciones del telescopio ("Refractor 70/600 mm · Montura ... · Ocular ... mm · Mag lím ..."), controles ("Manual (Flechas)", "Traqueo GoTo FIJO").
- `GotoTabletScreen.java` — etiquetas de la tablet GoTo.
- `TelescopePartBlock.java` — mensajes de ensamblaje y ensamblaje.
- `CieloRealMod.java` — posibles textos de ítems/bloques.

---

## 6. Recursos (`src/main/resources/`)

| Ruta | Contenido |
|---|---|
| `assets/cieloreal/ephemeris/de440s.bsp` | Efemérides JPL DE440s (Sol, Luna, planetas, Plutón). |
| `assets/cieloreal/data/stars.bin` | Catálogo de estrellas binario. |
| `assets/cieloreal/data/locations.json` | Sitios de observación predefinidos. |
| `assets/cieloreal/textures/sky/*.jpg` / `*.png` | Sol, Luna, planetas, Vía Láctea, anillos de Saturno. |
| `assets/cieloreal/textures/item/celestial_chart.png` | Textura del objeto carta celeste. |
| `assets/cieloreal/models/item/celestial_chart.json` | Modelo del ítem carta celeste. |
| `data/cieloreal/recipes/celestial_chart.json` | Receta de fabricación. |
| `pack.mcmeta` | Metadatos del pack de recursos. |

---

## 7. Configuración persistida

`config/cieloreal.json`: sitio, modo de reloj, velocidad de rotación, apertura/distancia focal del telescopio, ocular, diagonal, opciones de visualización del cielo (líneas, etiquetas, estrellas, DSO, cuadrícula, Vía Láctea).

---

## 8. Puntos de extensión para los cambios solicitados por el usuario

| Solicitud del usuario | Archivo(s) a modificar |
|---|---|
| Estrellas bordes / abajo no se ven | `SkyGL.drawStars()` (minSinAlt, starVisibility), `SkyHooks.renderWorld()` (opt.minSinAlt) |
| Oculares solo mm (no aumento) | `TargetHud.specLine` |
| Planetas fases incorrectas (Venus/Saturno) | `SkyGL.bodyKind()`, `SkyGL.drawBodySphere()` (uMode 3), `SolarSystem.magnitude()` |
| Mapa 3D Luna de Venus | `SkyTextures` (textura venus), `SkyGL` uMode 2/3 |
| Punto centro (estrella) sobre planetas | `SkyGL.bodyKind()` (kind 0 = no resolved disk), `isDiskResolved()` |
| Sobreexposición / partes quemadas | `SkyGL` fragment shader uMode 3 (tone mapping, shade, amb) |
| Montura GOTO: arriba/abajo = declinación, derecha/izquierda = latitud | `MouseHandlerMixin.turnPlayer()`, `TelescopeControl.fillTrackingFrame()`, `TelescopeBlockEntity.tick()` |
| Quitar flechas, usar ratón | `MouseHandlerMixin` (habilitar ratón para mover montura), `TargetHud` (actualizar textos de controles) |
| Estrellas puntuales, brillo por magnitud | `SkyGL.drawStars()` (half size, flux por mag) |
| Animaciones montura ecuatorial con declinación | `TelescopeControl.computePoleBasis()`, `TelescopeBlockEntityRenderer` |
| Contrapesos monturas | `TelescopeBlockEntityRenderer` (modelo del bloque con contrapesos) |
| Ocular sin diagonal = ver al revés | `TargetHud` (invertir imagen), `TelescopeBlockEntityRenderer` |
| Telescopio tapa la vista | `TargetHud` (viñeta), o no renderizar modelo del tubo dentro del FOV |

---

## 9. Notas importantes

- El mod está en **español por defecto** (textos hardcodeados en ES con fallback EN en algunas pantallas).
- El telescopio tiene parámetros fijos: apertura 70 mm, distancia focal 600 mm, oculares 8 mm y 20 mm, diagonal 90° opcional.
- Las monturas disponibles: Altazimutal, Ecuatorial, Ecuatorial GoTo.
- La tablet GoTo solo funciona con montura Ecuatorial GoTo.
- `SkyGL` usa OpenGL 3.2 core (GLSL 150) con shaders embebidos como strings Java.
- No se usa framebuffer ni depth writes en el cielo (additive blending, sin interacción con shaders del terreno de Minecraft).
- La deduplicación de DSO en `SkyGL.drawDso()` evita que M42/M43/etc. se solapen en Orión.

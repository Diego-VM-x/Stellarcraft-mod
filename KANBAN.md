# Tablero Kanban — CieloReal / Stellarcraft (Fabric 1.20.1)

_Actualizado: 2026-12-15_

## Hecho (Done)
- [x] Catalogo bilingue ES/EN: `CatalogLang`, `CatalogText` (105 nombres comunes DSO, tipos, cuerpos), `DeepSkyCatalog`, `ConstellationCatalog`, `LocationCatalog`, `SkyPicker`, `ChartSelection`.
- [x] `constellations.json`: Quilla/Carina, Pez Dorado, Serpiente Cabeza/Cola, espacios Unicode normalizados.
- [x] `dso.bin`: M17 "Omega Nebula", M76 "Little Dumbbell Nebula".
- [x] Cache compartido `SkyCache` (Instant + sitio).
- [x] Telescopio GoTo: objetivo EQ/BODY/NONE persistente, movimiento propio, resolucion por snapshot, `TelescopeControl`, frame de traqueo, auto-traqueo al entrar.
- [x] Controles: raton cancelado; T fija traqueo GoTo / manual con flechas; Shift sale del telescopio.
- [x] Pantallas bilingues: GoTo, Catalogo, Carta Celeste, Config HUD, Ubicacion, mensajes de montaje del telescopio y HUD.
- [x] Estrellas: shader modo 5 sin halo (nucleo nitido + borde AA), radio reducido; sin estrellas telescopicas duplicadas.
- [x] Cuerpos: shader analitico esfera (modo 3) con quad NDC, tamano minimo garantizado, limb duro; Luna con polo norte lunar IAU (orientacion/angulo de posicion real).
- [x] `SkyTextures`: revertido al sistema anterior de imagenes DSO (recortes DSS2/color 512 px en cache `config/stellarcraft_cache/dso512_<indice>.jpg` + texturas locales `dso_galaxy/nebula/planetary/globular/cluster.jpg` como respaldo); eliminado el pipeline hi-res 1024/2048 con costuras.
- [x] `SkyGL`: DSO en un solo pase (sin doble imagen), buffers reutilizables, menos asignaciones por frame.
- [x] Recursos muertos eliminados: `CelestialCatalogLoader`, `CelestialObject`, shaders `dso_additive`, `textures/celestial`, `dso_catalog.json`.
- [x] `TargetHud`: usa `SkyCache`, frame de traqueo, nombres localizados, modo FIJO/Manual (solo flechas), menos asignaciones.
- [x] `.gradlew.bat build --offline` OK (28 tests pasan). Jar: `build/libs/stellarcraft-fabric-0.3.0.jar`.

## En curso / Verificacion en juego (Doing)
- [ ] Probar en cliente: Luna en zoom alto y cerca del limbo (no desaparece, no se estira), fase y orientacion.
- [ ] Probar Saturno (anillos) y lunas galileanas con el nuevo shader.
- [ ] Probar GoTo: fijar objetivo, T alterna traqueo fijo / flechas, Shift salir.
- [ ] Probar DSO en juego: M42/M31 deben volver a verse con el sistema anterior (sin recortes 1024/2048 ni costuras).

## Por hacer (To do)
- [ ] Anadir tests JUnit para nombres bilingues de constelaciones/cuerpos y matematica de seguimiento.
- [ ] Opcional: libracion lunar y texturas de planetas de mayor resolucion.
- [ ] Revision final de rendimiento con F3 en juego.

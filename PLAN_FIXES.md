# Plan de corrección - CieloReal-Fabric

## Problemas identificados

### 1. Sistema día/noche no sincroniza con la luz del mundo
**Ubicación:** `SkyHooks.java` (líneas 127-145) y `SkyGL.java` (shader uMode 6)

**Causa:** El cálculo de `worldLightLevel` en SkyHooks parece correcto, pero:
- El shader (uMode 6) usa `uOvercast` y `uMoonGlow` pero no recibe correctamente `worldLightLevel` para atenuar la luna
- La luna se renderiza en `drawBodies()` con visibilidad calculada por `bodyVisibility()` que no considera bien la luz diurna

### 2. Luna se pone negra de día (debe verse brillante la parte iluminada)
**Ubicación:** `SkyGL.java` líneas 769-775 (drawBodies) y shader uMode 3 (líneas 115-125)

**Causa:** 
- En `drawBodies()`, cuando no hay telescopio y no es HD moon, se dibuja solo un "glow" (líneas 770-774) sin el disco real
- El shader uMode 3 para cuerpos rocosos (kind=1) usa `shade = term * mix(lit, max(nl, 0.0), 0.30) * 0.92` con `amb = 0.020` - muy oscuro
- Durante el día, `bodyVisibility()` retorna valores muy bajos por la luz solar

### 3. Telescopio desaparece al acercarse
**Ubicación:** `TelescopeBlockEntityRenderer.java` líneas 53-63

**Causa:** Código que oculta el telescopio cuando:
- `viewDir.dot(toTele) > 0.72` (mirando hacia el telescopio)
- `playerEye.distanceTo(telePos) < 5.0` (a menos de 5 bloques)
Esto es demasiado agresivo y hace que desaparezca al acercarse.

### 4. Cámara debe pasar al frente del telescopio (no atrás)
**Ubicación:** `TelescopeControl.java` líneas 96-99 y `MouseHandlerMixin.java` líneas 162-163

**Causa:** Minecraft usa la posición del ojo del jugador como cámara. El código actual solo rota la vista (`setYRot`, `setXRot`) pero no mueve la posición de la cámara al ocular del telescopio.

### 5. Animaciones y barra del contrapeso no se mueven
**Ubicación:** `TelescopeBlockEntity.java` (campo `counterweightPos`) y `TelescopeBlockEntityRenderer.java` (línea 119)

**Causa:** 
- `counterweightPos` nunca se actualiza durante el slewing
- En `tick()` (líneas 170-185) se actualiza `yawDeg` y `pitchDeg` pero no `counterweightPos`
- El renderer usa `be.counterweightPos` pero siempre está en 0.5 (valor por defecto)

---

## Soluciones propuestas

### Fix 1: Sincronización día/noche y luna visible de día

**Archivos a modificar:**
1. `SkyHooks.java` - Mejorar cálculo de worldLightLevel y pasarlo correctamente
2. `SkyGL.java` - Modificar shader uMode 3 para luna (kind=1) para que tenga brillo mínimo visible
3. `SkyGL.java` - En `drawBodies()`, renderizar el disco lunar real (uMode 3) incluso sin telescopio cuando la luna está arriba del horizonte

**Cambios específicos:**
- En shader uMode 3 (líneas 115-125): aumentar `amb` de 0.020 a 0.15 para cuerpos rocosos (luna) para que se vea la parte iluminada incluso en terminador
- En `drawBodies()` (líneas 769-775): quitar la condición `!opt.scoping && !opt.hdMoon` y siempre renderizar el disco lunar con uMode 3 cuando `body.isMoon()` y `bodyH[2] > opt.minSinAlt`
- Asegurar que `opt.worldLightLevel` se pase al shader y se use para modular estrellas/DSOs pero NO para la luna (la luna debe verse de día)

### Fix 2: Telescopio no desaparece al acercarse

**Archivo:** `TelescopeBlockEntityRenderer.java` líneas 53-63

**Cambio:** 
- Aumentar la distancia mínima de 5.0 a 2.0 bloques
- Cambiar el umbral de dot product de 0.72 a 0.95 (solo ocultar cuando está prácticamente en el ocular)
- O mejor: solo ocultar cuando `st.telescopeActive` Y el jugador está EN el ocular (mirando a través)

### Fix 3: Cámara al frente del telescopio (ocular)

**Archivos:** 
1. `TelescopeControl.java` - Agregar lógica para offset de cámara
2. `MouseHandlerMixin.java` - Aplicar offset de cámara
3. Posiblemente un Mixin en `GameRenderer` o `Camera` para mover la posición del ojo

**Enfoque:** 
- Calcular la posición del ocular en coordenadas mundiales basándose en `be.getBlockPos()`, `yawDeg`, `pitchDeg`
- En `fillTrackingFrame()` y `stellarcraft$telescopeTurn()`, además de rotar al jugador, setear `mc.player.setEyePosition()` o usar un Mixin en Camera para offset de posición
- La distancia del ocular al pivote es ~1.5-2 bloques hacia adelante del tubo

### Fix 4: Animación del contrapeso

**Archivo:** `TelescopeBlockEntity.java` método `tick()` líneas 170-185

**Cambio:** 
- Durante slewing, animar `counterweightPos` basado en `pitchDeg` (altura del tubo)
- Cuando el tubo sube (pitch aumenta), el contrapeso baja (counterweightPos aumenta)
- Cuando el tubo baja, el contrapeso sube
- Rango: 0.2 (arriba) a 0.8 (abajo) para movimiento visible
- Suavizar con lerp para animación fluida

---

## Orden de implementación

1. **Fix 1** (luna/día-noche) - Crítico para gameplay
2. **Fix 2** (telescopio desaparece) - Fácil y molesto
3. **Fix 4** (contrapeso) - Visual, mejora inmersión
4. **Fix 3** (cámara ocular) - Más complejo, requiere Mixin en Camera

---

## Verificación

Cada fix debe probarse:
- Fix 1: Luna visible y brillante de día, transición día/noche suave
- Fix 2: Telescopio visible al acercarse, solo oculta en ocular activo
- Fix 3: Al activar telescopio, cámara se posiciona en ocular
- Fix 4: Contrapeso se mueve suavemente opuesto al tubo durante slewing
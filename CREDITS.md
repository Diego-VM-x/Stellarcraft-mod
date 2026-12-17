# Créditos y licencias — Cielo Real

Cielo Real (`com.norelys.cieloreal`, `cieloreal`) usa datos y mapas astronómicos públicos de terceros.
El **código original** del mod se distribuye bajo la licencia MIT (ver `LICENSE`). Los **datos derivados**
incluidos en el JAR conservan las licencias de sus fuentes (abajo). Si redistribuyes el mod o datos derivados,
debes mantener estos créditos y las licencias indicadas.

## Datos y recursos incluidos

| Recurso en el mod | Fuente | Autor / crédito | Licencia | Transformación |
|---|---|---|---|---|
| `ephemeris/de440s.bsp` | [JPL DE440s](https://naif.jpl.nasa.gov/pub/naif/generic_kernels/spk/planets/) (NASA/JPL-Caltech, NAIF/DAF SPK) | NASA/JPL-Caltech | Obra del Gobierno de EE. UU. (dominio público; uso libre con atribución) | Sin modificar (32,7 MB). Cobertura 1849-12-26 a 2150-01-22. |
| `data/stars.bin` | [HYG Database v4.1](https://www.astronexus.com/projects/hyg) (David Nash) | David Nash / HYG Database | [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/) | Subconjunto de 118,452 estrellas (magnitud ≤ 12.5, sin el Sol), reordenado por magnitud y convertido a binario propio (RA en horas, Dec en grados, color CI, movimiento propio, distancia, nombre, constelación, tipo espectral). |
| `data/dso.bin` | [OpenNGC](https://github.com/mattiaverga/OpenNGC) + `addendum.csv` | Mattia Verga y colaboradores | [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/) | 678 objetos: todos los Messier con datos y NGC/IC/galaxias brillantes (magnitud ≤ 10.5) de los tipos incluidos; binario propio. |
| `data/constellations.json` | [d3-celestial](https://github.com/ofrohn/d3-celestial) (`constellations.lines.json`, `constellations.json`) | Olaf Frohn | [BSD-3-Clause](https://github.com/ofrohn/d3-celestial/blob/master/LICENSE) | Líneas de constelación y etiquetas convertidas a JSON compacto; los nombres en español (`es`) provienen del proyecto original. |
| `data/locations.json` | [countries-states-cities-database](https://github.com/dr5hn/countries-states-cities-database) (`countries.json`, `states.json`) | dr5hn y colaboradores; incluye datos de © OpenStreetMap contributors | [ODbL 1.0](https://opendatacommons.org/licenses/odbl/1-0/) | 250 países y 5,323 estados/provincias con coordenadas representativas y nombre en español cuando existe; base de datos derivada bajo ODbL. |
| `textures/sky/milkyway.jpg` | [ESO — The Milky Way panorama (eso0932a)](https://www.eso.org/public/images/eso0932a/) | ESO / Serge Brunier | [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) | Panorama ecuatorial galáctico reducido a 4096×2048 JPEG (calidad 88). |
| `textures/sky/sun.jpg`, `mercury.jpg`, `venus.jpg`, `mars.jpg`, `jupiter.jpg`, `saturn.jpg`, `uranus.jpg`, `neptune.jpg`, `saturn_ring.png` | [Solar System Scope — Solar Textures](https://www.solarsystemscope.com/textures/) | Solar System Scope | [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) | Mapas equirectangulares 2k reempaquetados como JPEG; `saturn_ring.png` es la tira alfa original (aún no dibujada). |
| `textures/sky/moon.jpg`, `moon_hd.jpg` | [NASA SVS — CGI Moon Kit](https://svs.gsfc.nasa.gov/4720) (mapa de color adaptado del *Hapke Normalized WAC Mosaic* de LRO/LROC) | NASA/GSFC Scientific Visualization Studio; LRO/LROC; ASU | Obra del Gobierno de EE. UU. (dominio público; directrices de uso de medios de NASA) | `moon.jpg` 4096×2048 y `moon_hd.jpg` 8192×4096 en JPEG; obtenidos a través de un espejo listado en `tools`/`data-src`. |
| `textures/item/celestial_chart.png` | Icono pixel-art propio | Norelys | MIT | Generado por `tools/build_data.py`. |

Los archivos originales descargados se conservan en `data-src/` (no se incluyen en el JAR) y el proceso de
generación reproducible está en `tools/build_data.py`.

## Datos codificados en el código

- **Lluvias de meteoros** (`Meteors.java`): fechas de máximo, radiante geocéntrico, ZHR y velocidad aproximados de
  la *Working List of Visual Meteor Showers* de la [International Meteor Organization (IMO)](https://www.imo.net/resources/calendar/),
  codificados a mano como referencia informativa. Los meteoros dibujados son decorativos y deterministas.
- **Constantes astronómicas**: época J2000, GMST IAU 1982, precesión IAU 1976, radios y parámetros WGS84,
  fórmulas de magnitud planetaria (Meeus / Mallama-Hilton) y de la Luna (Allen), tomadas de la literatura pública.

## Herramientas de desarrollo

ForgeGradle 6, Forge 47.4.29, SpongePowered Mixin, Gradle 8.9, JUnit 5, Python/Pillow y `jplephem` (solo para
generar datos y verificar las efemérides en pruebas; no se distribuyen con el mod).

## Nota sobre versiones de datos

Los catálogos son estáticos (versión 0.1.0 del mod). Cielo Real no descarga datos en tiempo de ejecución ni incluye
catálogos opcionales adicionales todavía. Las licencias CC BY-SA 4.0 y ODbL de los datos derivados implican que
esas porciones se comparten bajo las mismas condiciones; el código MIT es independiente.

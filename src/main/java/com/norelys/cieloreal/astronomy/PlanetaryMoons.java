package com.norelys.cieloreal.astronomy;

/**
 * Catálogo de satélites naturales de planetas enanos y planetas (Fobos/Deimos, galileanas, mayores e
 * irregulares conocidas de Saturno, Urano, Neptuno y Caronte y compañía en Plutón).
 * <p>
 * Los elementos orbitales medios proceden de las tablas de elementos medios de satélites del JPL
 * (https://ssd.jpl.nasa.gov/sats/elem/) y los radios, magnitudes absolutas y colores de Stellarium /
 * JPL (https://ssd.jpl.nasa.gov/sats/phys_par/). Los satélites no están en DE440s, así que se calculan
 * con una órbita kepleriana media alrededor de su planeta padre; la precisión típica es de decenas de
 * arcosegundos, suficiente para dibujar y apuntar con el telescopio del mod.
 */
public final class PlanetaryMoons {
    private PlanetaryMoons() {}

    public static final int FRAME_ECLIPTIC = 0;
    /** Plano de referencia dado por el polo (poleRaDeg, poleDecDeg), p. ej. ecuador del planeta o plano de Laplace. */
    public static final int FRAME_PLANE = 1;

    public static final class MoonDef {
        public final String id, name, parentId;
        public final int naifId;
        public final double radiusKm, absMag;
        public final float cr, cg, cb;
        public final double aKm, e, incDeg, nodeDeg, argPeriDeg, meanAnomDeg;
        public final double periodDays, apsisPeriodYr, nodePeriodYr;
        /** Signo de la precesión del pericentro que reproduce el período sidéreo observado (-1, 0 o +1). */
        public final int apsisSign;
        public final double epochJd;
        public final int frame;
        public final double poleRaDeg, poleDecDeg;

        MoonDef(String id, String name, String parentId, int naifId, double radiusKm, double absMag,
                float cr, float cg, float cb, double aKm, double e, double incDeg, double nodeDeg,
                double argPeriDeg, double meanAnomDeg, double periodDays, double apsisPeriodYr,
                double nodePeriodYr, int apsisSign, double epochJd, int frame, double poleRaDeg, double poleDecDeg) {
            this.id = id; this.name = name; this.parentId = parentId; this.naifId = naifId;
            this.radiusKm = radiusKm; this.absMag = absMag; this.cr = cr; this.cg = cg; this.cb = cb;
            this.aKm = aKm; this.e = e; this.incDeg = incDeg; this.nodeDeg = nodeDeg;
            this.argPeriDeg = argPeriDeg; this.meanAnomDeg = meanAnomDeg; this.periodDays = periodDays;
            this.apsisPeriodYr = apsisPeriodYr; this.nodePeriodYr = nodePeriodYr;
            this.apsisSign = apsisSign; this.epochJd = epochJd; this.frame = frame;
            this.poleRaDeg = poleRaDeg; this.poleDecDeg = poleDecDeg;
        }
    }

    private static final double DEG = Math.PI / 180.0;
    private static final double EPSILON_J2000 = 23.4392911 * DEG;
    private static final double COS_EPS = Math.cos(EPSILON_J2000), SIN_EPS = Math.sin(EPSILON_J2000);
    private static final double YEAR_DAYS = 365.25;

    private static final MoonDef[] DEFS = {
        new MoonDef("phobos", "Phobos", "mars", 401, 11.08000, 11.800, 1.000f, 0.9190f, 0.8060f,
                9375.00000, 0.01500000, 1.1000, 169.20, 216.30, 189.70,
                0.318700000, 1.10000, 2.30000, -1, 2451545.0000, FRAME_PLANE, 317.70, 52.900),
        new MoonDef("deimos", "Deimos", "mars", 402, 6.200000, 12.890, 1.000f, 0.9300f, 0.8320f,
                23457.0000, 0.000000, 1.8000, 54.300, 0.0000, 205.00,
                1.26250000, 0.00000, 56.2000, 0, 2451545.0000, FRAME_PLANE, 316.60, 53.500),
        new MoonDef("io", "Io", "jupiter", 501, 1821.490, -1.6800, 1.000f, 0.8850f, 0.5980f,
                421800.000, 0.004000000, 0.0000, 0.0000, 49.100, 330.90,
                1.76273200, 1.33300, 0.00000, -1, 2451545.0000, FRAME_PLANE, 268.10, 64.500),
        new MoonDef("europa", "Europa", "jupiter", 502, 1560.800, -1.4100, 1.000f, 0.9680f, 0.8870f,
                671100.000, 0.009000000, 0.50000, 184.00, 45.000, 345.40,
                3.52546300, 1.39400, 30.2020, -1, 2451545.0000, FRAME_PLANE, 268.10, 64.500),
        new MoonDef("ganymede", "Ganymede", "jupiter", 503, 2631.200, -2.0900, 1.000f, 0.9620f, 0.8710f,
                1070400.00, 0.001000000, 0.20000, 58.500, 198.30, 324.80,
                7.15558800, 68.3010, 137.812, 1, 2451545.0000, FRAME_PLANE, 268.20, 64.600),
        new MoonDef("callisto", "Callisto", "jupiter", 504, 2410.300, -1.0500, 1.000f, 0.9790f, 0.8970f,
                1882700.00, 0.007000000, 0.30000, 309.10, 43.800, 87.400,
                16.6904400, 277.921, 577.264, 1, 2451545.0000, FRAME_PLANE, 268.70, 64.800),
        new MoonDef("amalthea", "Amalthea", "jupiter", 505, 83.50000, 7.4000, 1.000f, 0.6270f, 0.4920f,
                181400.000, 0.003000000, 0.40000, 282.90, 180.10, 310.60,
                0.499918000, 0.196000, 0.393000, 1, 2451545.0000, FRAME_PLANE, 268.10, 64.500),
        new MoonDef("thebe", "Thebe", "jupiter", 514, 49.30000, 9.0000, 1.000f, 0.9000f, 0.7500f,
                221900.000, 0.01800000, 1.1000, 340.40, 26.600, 182.10,
                0.676105000, 0.398000, 0.797000, -1, 2451545.0000, FRAME_PLANE, 268.10, 64.500),
        new MoonDef("himalia", "Himalia", "jupiter", 506, 85.00000, 8.1400, 1.000f, 0.9000f, 0.7500f,
                11439000.0, 0.1600000, 28.400, 64.200, 321.10, 78.300,
                249.909000, 187.400, 297.100, 1, 2451545.0000, FRAME_ECLIPTIC, 0.0000, 0.0000),
        new MoonDef("elara", "Elara", "jupiter", 507, 40.00000, 10.000, 1.000f, 0.9000f, 0.7500f,
                11710700.0, 0.2120000, 27.800, 112.80, 129.90, 346.90,
                258.886100, 173.000, 270.900, 1, 2451545.0000, FRAME_ECLIPTIC, 0.0000, 0.0000),
        new MoonDef("pasiphae", "Pasiphae", "jupiter", 508, 18.00000, 10.330, 1.000f, 0.9000f, 0.7500f,
                23463200.0, 0.4120000, 148.30, 315.70, 172.80, 279.30,
                734.421500, 60.6000, 79.2000, -1, 2451545.0000, FRAME_ECLIPTIC, 0.0000, 0.0000),
        new MoonDef("sinope", "Sinope", "jupiter", 509, 14.00000, 11.600, 1.000f, 0.9000f, 0.7500f,
                23679300.0, 0.2620000, 157.30, 308.00, 354.30, 157.40,
                744.595100, 57.0000, 93.1000, 1, 2451545.0000, FRAME_ECLIPTIC, 0.0000, 0.0000),
        new MoonDef("lysithea", "Lysithea", "jupiter", 510, 12.00000, 11.700, 1.000f, 0.9000f, 0.7500f,
                11699100.0, 0.1170000, 27.700, 9.2000, 48.300, 328.50,
                258.503500, 178.900, 290.600, 1, 2451545.0000, FRAME_ECLIPTIC, 0.0000, 0.0000),
        new MoonDef("carme", "Carme", "jupiter", 511, 15.00000, 11.300, 1.000f, 0.9000f, 0.7500f,
                23139200.0, 0.2610000, 164.60, 115.50, 6.5000, 259.50,
                719.280600, 50.9000, 89.0000, 1, 2451545.0000, FRAME_ECLIPTIC, 0.0000, 0.0000),
        new MoonDef("ananke", "Ananke", "jupiter", 512, 10.00000, 12.200, 1.000f, 0.9000f, 0.7500f,
                21029500.0, 0.2380000, 147.60, 13.700, 78.800, 271.70,
                623.109700, 80.8000, 115.500, -1, 2451545.0000, FRAME_ECLIPTIC, 0.0000, 0.0000),
        new MoonDef("leda", "Leda", "jupiter", 513, 5.000000, 13.500, 1.000f, 0.9000f, 0.7500f,
                11145200.0, 0.1620000, 28.200, 216.90, 271.30, 232.60,
                240.326400, 194.900, 309.400, -1, 2451545.0000, FRAME_ECLIPTIC, 0.0000, 0.0000),
        new MoonDef("themisto", "Themisto", "jupiter", 518, 10.00000, 9.7630, 0.9000f, 0.9000f, 0.9000f,
                7397000.00, 0.2570000, 44.300, 202.70, 236.30, 289.10,
                129.968100, 626.400, 648.500, 1, 2451545.0000, FRAME_ECLIPTIC, 0.0000, 0.0000),
        new MoonDef("carpo", "Carpo", "jupiter", 546, 10.00000, 9.7630, 0.9000f, 0.9000f, 0.9000f,
                17039500.0, 0.4150000, 53.300, 52.100, 90.500, 336.60,
                454.400000, 285.100, 182.000, 1, 2451545.0000, FRAME_ECLIPTIC, 0.0000, 0.0000),
        new MoonDef("valetudo", "Valetudo", "jupiter", 562, 10.00000, 9.7630, 0.9000f, 0.9000f, 0.9000f,
                18690100.0, 0.2170000, 34.500, 291.20, 316.30, 90.500,
                522.074300, 106.300, 147.100, 1, 2451545.0000, FRAME_ECLIPTIC, 0.0000, 0.0000),
        new MoonDef("mimas", "Mimas", "saturn", 601, 198.2000, 3.3000, 1.000f, 0.9830f, 0.9720f,
                186000.000, 0.02000000, 1.6000, 66.200, 160.40, 275.30,
                0.942422000, 0.493000, 0.986000, 1, 2451545.0000, FRAME_PLANE, 40.600, 83.500),
        new MoonDef("enceladus", "Enceladus", "saturn", 602, 252.1000, 2.1000, 1.000f, 0.9980f, 0.9910f,
                238400.000, 0.005000000, 0.0000, 0.0000, 119.50, 57.000,
                1.37021800, 2.91600, 0.00000, -1, 2451545.0000, FRAME_PLANE, 40.600, 83.500),
        new MoonDef("tethys", "Tethys", "saturn", 603, 531.1000, 0.60000, 0.9990f, 1.000f, 0.9990f,
                295000.000, 0.001000000, 1.1000, 273.00, 335.30, 0.0000,
                1.88780200, 0.00500000, 4.98200, 1, 2451545.0000, FRAME_PLANE, 40.600, 83.500),
        new MoonDef("dione", "Dione", "saturn", 604, 561.4000, 0.80000, 1.000f, 0.9800f, 0.9660f,
                377700.000, 0.002000000, 0.0000, 0.0000, 116.00, 212.00,
                2.73691600, 11.6980, 0.00000, 1, 2451545.0000, FRAME_PLANE, 40.600, 83.500),
        new MoonDef("rhea", "Rhea", "saturn", 605, 763.5000, 0.10000, 1.000f, 0.9810f, 0.9420f,
                527200.000, 0.001000000, 0.30000, 133.70, 44.300, 31.500,
                4.51750300, 33.9390, 35.7750, 1, 2451545.0000, FRAME_PLANE, 40.600, 83.500),
        new MoonDef("titan", "Titan", "saturn", 606, 2574.760, -1.2800, 1.000f, 0.8070f, 0.4530f,
                1221900.00, 0.02900000, 0.30000, 78.600, 78.300, 11.700,
                15.9454480, 346.680, 687.370, 1, 2451545.0000, FRAME_PLANE, 36.400, 84.000),
        new MoonDef("hyperion", "Hyperion", "saturn", 607, 135.0000, 4.6300, 1.000f, 0.9140f, 0.8350f,
                1481500.00, 0.1050000, 0.60000, 87.100, 214.00, 122.90,
                21.2766580, 20.8430, 257.625, 1, 2451545.0000, FRAME_PLANE, 40.200, 83.600),
        new MoonDef("iapetus", "Iapetus", "saturn", 608, 734.3000, 1.5000, 1.000f, 0.9730f, 0.9480f,
                3561700.00, 0.02800000, 7.6000, 86.500, 254.50, 74.800,
                79.3310020, 1662.90, 3130.30, 1, 2451545.0000, FRAME_PLANE, 288.70, 78.900),
        new MoonDef("phoebe", "Phoebe", "saturn", 609, 106.5000, 6.8900, 1.000f, 0.9000f, 0.7500f,
                12929400.0, 0.1640000, 175.20, 192.70, 240.30, 308.00,
                550.303910, 468.321, 741.483, 1, 2451545.0000, FRAME_PLANE, 276.00, 67.500),
        new MoonDef("janus", "Janus", "saturn", 610, 89.20000, 4.9000, 1.000f, 0.9000f, 0.7500f,
                151500.000, 0.007000000, 0.20000, 159.90, 11.100, 111.70,
                0.697353000, 0.240000, 0.482000, 1, 2451545.0000, FRAME_PLANE, 40.600, 83.500),
        new MoonDef("epimetheus", "Epimetheus", "saturn", 611, 58.20000, 6.1000, 1.000f, 0.9000f, 0.7500f,
                151400.000, 0.02000000, 0.30000, 189.80, 96.300, 197.20,
                0.697012000, 0.240000, 0.482000, -1, 2451545.0000, FRAME_PLANE, 40.600, 83.500),
        new MoonDef("prometheus", "Prometheus", "saturn", 616, 43.10000, 6.2000, 1.000f, 0.9000f, 0.7500f,
                139400.000, 0.002000000, 0.0000, 0.0000, 341.90, 135.40,
                0.615878000, 0.357000, 0.00000, -1, 2451545.0000, FRAME_PLANE, 40.600, 83.500),
        new MoonDef("pandora", "Pandora", "saturn", 617, 40.60000, 6.9000, 1.000f, 0.9000f, 0.7500f,
                141700.000, 0.004000000, 0.0000, 0.0000, 217.90, 123.90,
                0.631369000, 0.379000, 0.00000, -1, 2451545.0000, FRAME_PLANE, 40.600, 83.500),
        new MoonDef("helene", "Helene", "saturn", 612, 18.00000, 8.8000, 1.000f, 0.9000f, 0.7500f,
                377600.000, 0.007000000, 0.20000, 260.80, 194.30, -64.500,
                2.73691600, 5.82500, 11.7070, 1, 2451545.0000, FRAME_PLANE, 40.600, 83.500),
        new MoonDef("telesto", "Telesto", "saturn", 613, 12.40000, 9.1000, 1.000f, 0.9000f, 0.7500f,
                295000.000, 0.001000000, 1.2000, 242.10, 66.200, 360.00,
                1.88780200, 0.00500000, 4.98200, -1, 2451545.0000, FRAME_PLANE, 40.600, 83.500),
        new MoonDef("calypso", "Calypso", "saturn", 614, 9.600000, 9.4000, 1.000f, 0.9000f, 0.7500f,
                295000.000, 0.001000000, 1.5000, 326.60, 221.60, 0.0000,
                1.88780300, 0.00500000, 4.98300, -1, 2451545.0000, FRAME_PLANE, 40.600, 83.500),
        new MoonDef("atlas", "Atlas", "saturn", 615, 15.10000, 9.5000, 1.000f, 0.9000f, 0.7500f,
                137700.000, 0.001000000, 0.0000, 0.0000, 82.300, 289.10,
                0.604602000, 0.342000, 0.00000, -1, 2451545.0000, FRAME_PLANE, 40.600, 83.500),
        new MoonDef("pan", "Pan", "saturn", 618, 14.00000, 9.0323, 1.000f, 0.9000f, 0.7500f,
                133600.000, 0.000000, 0.0000, 0.0000, 0.0000, 146.60,
                0.575051000, 0.00000, 0.00000, 0, 2451545.0000, FRAME_PLANE, 40.600, 83.500),
        new MoonDef("siarnaq", "Siarnaq", "saturn", 629, 10.00000, 9.7630, 0.9000f, 0.9000f, 0.9000f,
                17881100.0, 0.3080000, 47.800, 64.000, 68.400, 62.700,
                892.679900, 680.600, 598.300, 1, 2451545.0000, FRAME_ECLIPTIC, 0.0000, 0.0000),
        new MoonDef("albiorix", "Albiorix", "saturn", 626, 10.00000, 9.7630, 0.9000f, 0.9000f, 0.9000f,
                16329200.0, 0.4820000, 36.800, 111.10, 62.800, 155.00,
                779.070100, 384.400, 434.300, 1, 2451545.0000, FRAME_ECLIPTIC, 0.0000, 0.0000),
        new MoonDef("kiviuq", "Kiviuq", "saturn", 624, 10.00000, 9.7630, 0.9000f, 0.9000f, 0.9000f,
                11307400.0, 0.2750000, 48.000, 352.70, 91.800, 183.20,
                448.907600, 1376.40, 1214.70, 1, 2451545.0000, FRAME_ECLIPTIC, 0.0000, 0.0000),
        new MoonDef("ijiraq", "Ijiraq", "saturn", 622, 10.00000, 9.7630, 0.9000f, 0.9000f, 0.9000f,
                11344700.0, 0.2930000, 49.200, 152.50, 68.600, 83.400,
                451.120100, 1480.80, 1223.00, 1, 2451545.0000, FRAME_ECLIPTIC, 0.0000, 0.0000),
        new MoonDef("paaliaq", "Paaliaq", "saturn", 620, 10.00000, 9.7630, 0.9000f, 0.9000f, 0.9000f,
                14997700.0, 0.3780000, 48.500, 353.20, 237.60, 318.20,
                685.715300, 846.200, 704.400, 1, 2451545.0000, FRAME_ECLIPTIC, 0.0000, 0.0000),
        new MoonDef("ymir", "Ymir", "saturn", 619, 10.00000, 9.7630, 0.9000f, 0.9000f, 0.9000f,
                22955600.0, 0.3380000, 172.30, 204.50, 45.300, 167.50,
                1298.68190, 154.500, 267.800, 1, 2451545.0000, FRAME_ECLIPTIC, 0.0000, 0.0000),
        new MoonDef("miranda", "Miranda", "uranus", 705, 235.8000, 3.6000, 1.000f, 0.9020f, 0.8710f,
                129846.000, 0.001000000, 4.4000, 100.90, 154.80, 73.000,
                1.41347900, 8.93900, 17.7870, 1, 2451545.0000, FRAME_PLANE, 257.31, -15.175),
        new MoonDef("ariel", "Ariel", "uranus", 701, 578.9000, 1.4500, 1.000f, 0.8490f, 0.7310f,
                190929.000, 0.001000000, 0.0000, 0.0000, 9.6000, 193.50,
                2.52037900, 28.9010, 0.00000, 1, 2451545.0000, FRAME_PLANE, 257.31, -15.175),
        new MoonDef("umbriel", "Umbriel", "uranus", 702, 584.7000, 2.1000, 1.000f, 0.9560f, 0.9560f,
                265986.000, 0.004000000, 0.10000, 174.80, 183.40, 253.00,
                4.14417700, 64.1260, 129.945, 1, 2451545.0000, FRAME_PLANE, 257.31, -15.175),
        new MoonDef("titania", "Titania", "uranus", 703, 788.9000, 1.0200, 1.000f, 0.8750f, 0.7790f,
                436298.000, 0.002000000, 0.10000, 29.500, 184.00, 68.100,
                8.70586900, 579.928, 1644.65, 1, 2451545.0000, FRAME_PLANE, 257.31, -15.175),
        new MoonDef("oberon", "Oberon", "uranus", 704, 761.4000, 1.2300, 1.000f, 0.8750f, 0.7980f,
                583511.000, 0.002000000, 0.10000, 76.800, 132.20, 143.60,
                13.4632370, 158.604, 192.798, 1, 2451545.0000, FRAME_PLANE, 257.31, -15.175),
        new MoonDef("puck", "Puck", "uranus", 715, 77.00000, 7.5000, 1.000f, 0.9000f, 0.7500f,
                86004.0000, 0.000000, 0.30000, 216.10, 0.0000, 50.100,
                0.761833000, 2.22600, 4.45400, -1, 2451545.0000, FRAME_PLANE, 257.31, -15.175),
        new MoonDef("caliban", "Caliban", "uranus", 716, 10.00000, 9.7630, 0.9000f, 0.9000f, 0.9000f,
                7167000.00, 0.2000000, 141.40, 174.90, 349.70, 241.20,
                580.000000, 8795.00, 6483.00, 1, 2458849.5000, FRAME_ECLIPTIC, 0.0000, 0.0000),
        new MoonDef("sycorax", "Sycorax", "uranus", 717, 10.00000, 9.7630, 0.9000f, 0.9000f, 0.9000f,
                12193200.0, 0.5200000, 157.00, 267.10, 25.400, 332.10,
                1286.00000, 1394.00, 1863.00, 1, 2458849.5000, FRAME_ECLIPTIC, 0.0000, 0.0000),
        new MoonDef("prospero", "Prospero", "uranus", 718, 10.00000, 9.7630, 0.9000f, 0.9000f, 0.9000f,
                16221000.0, 0.4410000, 149.40, 324.50, 180.40, 197.60,
                1974.00000, 1154.00, 1369.00, 1, 2458849.5000, FRAME_ECLIPTIC, 0.0000, 0.0000),
        new MoonDef("setebos", "Setebos", "uranus", 719, 10.00000, 9.7630, 0.9000f, 0.9000f, 0.9000f,
                17519800.0, 0.5790000, 153.90, 244.70, 356.10, 148.00,
                2215.00000, 48.0000, 48.0000, 1, 2458849.5000, FRAME_ECLIPTIC, 0.0000, 0.0000),
        new MoonDef("stephano", "Stephano", "uranus", 720, 10.00000, 9.7630, 0.9000f, 0.9000f, 0.9000f,
                7951400.00, 0.2350000, 143.60, 193.30, 17.100, 164.40,
                677.000000, 5469.00, 5190.00, 1, 2458849.5000, FRAME_ECLIPTIC, 0.0000, 0.0000),
        new MoonDef("trinculo", "Trinculo", "uranus", 721, 10.00000, 9.7630, 0.9000f, 0.9000f, 0.9000f,
                8502600.00, 0.2200000, 167.10, 196.50, 162.20, 55.600,
                749.000000, 2589.00, 4265.00, 1, 2458849.5000, FRAME_ECLIPTIC, 0.0000, 0.0000),
        new MoonDef("francisco", "Francisco", "uranus", 722, 10.00000, 9.7630, 0.9000f, 0.9000f, 0.9000f,
                4275700.00, 0.1440000, 146.80, 101.90, 137.60, 288.40,
                267.000000, 12473.0, 14419.0, 1, 2458849.5000, FRAME_ECLIPTIC, 0.0000, 0.0000),
        new MoonDef("margaret", "Margaret", "uranus", 723, 10.00000, 9.7630, 0.9000f, 0.9000f, 0.9000f,
                14425000.0, 0.6420000, 60.500, 0.90000, 90.700, 115.90,
                1655.00000, 0.00000, 1002.00, 0, 2458849.5000, FRAME_ECLIPTIC, 0.0000, 0.0000),
        new MoonDef("ferdinand", "Ferdinand", "uranus", 724, 10.00000, 9.7630, 0.9000f, 0.9000f, 0.9000f,
                20421400.0, 0.3950000, 169.20, 223.90, 166.90, 172.30,
                2788.00000, 747.000, 1001.00, 1, 2458849.5000, FRAME_ECLIPTIC, 0.0000, 0.0000),
        new MoonDef("triton", "Triton", "neptune", 801, 1352.600, -1.2400, 0.9610f, 1.000f, 0.8190f,
                354800.000, 0.000000, 157.30, 177.70, 0.0000, 63.000,
                5.87920000, 675.200, 299.400, 1, 2451545.0000, FRAME_PLANE, 299.36, 43.460),
        new MoonDef("nereid", "Nereid", "neptune", 802, 170.0000, 4.0000, 1.000f, 0.9000f, 0.7500f,
                5513900.00, 0.7510000, 5.1000, 319.50, 296.80, 318.50,
                360.133039, 7990.43, 9426.33, -1, 2458849.5000, FRAME_ECLIPTIC, 0.0000, 0.0000),
        new MoonDef("proteus", "Proteus", "neptune", 808, 208.0000, 5.6000, 1.000f, 0.9000f, 0.7500f,
                117700.000, 0.001000000, 0.60000, 355.50, 357.20, 297.40,
                1.12290000, 6.50000, 13.1000, 1, 2451545.0000, FRAME_PLANE, 299.36, 43.460),
        new MoonDef("larissa", "Larissa", "neptune", 807, 96.00000, 7.3000, 1.000f, 0.9000f, 0.7500f,
                73600.0000, 0.001000000, 0.20000, 317.40, 222.00, 215.10,
                0.554900000, 1.30000, 2.50000, -1, 2451545.0000, FRAME_PLANE, 299.36, 43.460),
        new MoonDef("galatea", "Galatea", "neptune", 806, 79.00000, 7.6000, 1.000f, 0.9000f, 0.7500f,
                62000.0000, 0.001000000, 0.0000, 0.0000, 113.90, 12.000,
                0.429200000, 1.40000, 299.400, -1, 2451545.0000, FRAME_PLANE, 299.36, 43.460),
        new MoonDef("despina", "Despina", "neptune", 805, 74.00000, 7.9000, 1.000f, 0.9000f, 0.7500f,
                52600.0000, 0.001000000, 0.0000, 0.0000, 182.10, 354.10,
                0.334700000, 0.800000, 299.400, -1, 2451545.0000, FRAME_PLANE, 299.36, 43.460),
        new MoonDef("naiad", "Naiad", "neptune", 803, 29.00000, 7.4510, 1.000f, 0.9000f, 0.7500f,
                48300.0000, 0.001000000, 4.7000, 38.700, 144.50, 6.1000,
                0.295100000, 0.300000, 0.600000, 1, 2451545.0000, FRAME_PLANE, 299.36, 43.460),
        new MoonDef("thalassa", "Thalassa", "neptune", 804, 40.00000, 6.7527, 1.000f, 0.9000f, 0.7500f,
                50100.0000, 0.001000000, 0.20000, 124.70, 223.60, 3.0000,
                0.311800000, 0.300000, 0.700000, -1, 2451545.0000, FRAME_PLANE, 299.36, 43.460),
        new MoonDef("hippocamp", "Hippocamp", "neptune", 814, 10.00000, 9.7630, 0.9000f, 0.9000f, 0.9000f,
                105300.000, 0.001000000, 0.30000, 4.0000, 323.30, 322.30,
                0.950700000, 4.40000, 8.90000, 1, 2451545.0000, FRAME_PLANE, 299.36, 43.460),
        new MoonDef("halimede", "Halimede", "neptune", 809, 62.00000, 5.8010, 1.000f, 0.9000f, 0.7500f,
                16590500.0, 0.5210000, 119.60, 198.50, 157.90, 135.80,
                1879.00000, 5395.00, 5156.00, 1, 2458849.5000, FRAME_ECLIPTIC, 0.0000, 0.0000),
        new MoonDef("psamathe", "Psamathe", "neptune", 810, 40.00000, 6.7527, 1.000f, 0.9000f, 0.7500f,
                47646600.0, 0.4130000, 127.80, 302.90, 148.20, 183.20,
                9149.00000, 1484.00, 1333.00, -1, 2458849.5000, FRAME_ECLIPTIC, 0.0000, 0.0000),
        new MoonDef("sao", "Sao", "neptune", 811, 44.00000, 6.5457, 1.000f, 0.9000f, 0.7500f,
                22239900.0, 0.2960000, 50.200, 41.800, 93.500, 178.50,
                2919.00000, 0.00000, 4454.00, 0, 2458849.5000, FRAME_ECLIPTIC, 0.0000, 0.0000),
        new MoonDef("laomedeia", "Laomedeia", "neptune", 812, 42.00000, 6.6467, 1.000f, 0.9000f, 0.7500f,
                23499900.0, 0.4190000, 36.900, 57.600, 146.20, 248.10,
                3168.00000, 2255.00, 3154.00, -1, 2458849.5000, FRAME_ECLIPTIC, 0.0000, 0.0000),
        new MoonDef("neso", "Neso", "neptune", 813, 60.00000, 5.8722, 1.000f, 0.9000f, 0.7500f,
                49897800.0, 0.4550000, 128.40, 55.400, 89.800, 13.800,
                9805.00000, 0.00000, 1116.00, 0, 2458849.5000, FRAME_ECLIPTIC, 0.0000, 0.0000),
        new MoonDef("charon", "Charon", "pluto", 901, 606.0000, 0.90000, 0.9000f, 0.9000f, 0.9000f,
                19600.0000, 0.000000, 0.0000, 0.0000, 0.0000, 304.10,
                6.38722200, 0.00000, 0.00000, 0, 2451545.0000, FRAME_PLANE, 132.99, -6.1630),
        new MoonDef("nix", "Nix", "pluto", 902, 18.00000, 8.4866, 0.9000f, 0.9000f, 0.9000f,
                49300.0000, 0.01500000, 0.0000, 0.0000, 31.400, 338.20,
                24.8500000, 0.00000, 0.00000, 0, 2451545.0000, FRAME_PLANE, 132.99, -6.1630),
        new MoonDef("hydra", "Hydra", "pluto", 903, 18.50000, 8.4271, 0.9000f, 0.9000f, 0.9000f,
                65200.0000, 0.009000000, 0.30000, 114.30, 139.30, 335.00,
                38.2000000, 0.00000, 14.0000, 0, 2451545.0000, FRAME_PLANE, 132.99, -6.1630),
        new MoonDef("kerberos", "Kerberos", "pluto", 904, 6.000000, 10.872, 0.9000f, 0.9000f, 0.9000f,
                58300.0000, 0.01000000, 0.40000, 314.30, 32.100, 276.10,
                32.1700000, 0.00000, 9.00000, 0, 2451545.0000, FRAME_PLANE, 132.99, -6.1630),
        new MoonDef("styx", "Styx", "pluto", 905, 5.200000, 11.183, 0.9000f, 0.9000f, 0.9000f,
                43200.0000, 0.02500000, 0.0000, 0.0000, 322.50, 358.10,
                20.1600000, 0.00000, 0.00000, 0, 2451545.0000, FRAME_PLANE, 132.99, -6.1630)
    };

    public static MoonDef[] defs() { return DEFS; }

    /**
     * Posición del satélite relativa al centro de su planeta padre, en km, en el ecuador/equinoccio medio
     * J2000 (el mismo marco que usa DE440s en el mod).
     */
    public static double[] offsetJ2000Km(MoonDef m, double jdTdb) {
        double t = jdTdb - m.epochJd;
        double n = 360.0 / m.periodDays;
        double meanAnomaly = (m.meanAnomDeg + n * t) * DEG;
        double eccAnomaly = solveKepler(meanAnomaly, m.e);
        double nu = 2.0 * Math.atan2(Math.sqrt(1.0 + m.e) * Math.sin(eccAnomaly * 0.5),
                Math.sqrt(1.0 - m.e) * Math.cos(eccAnomaly * 0.5));
        double r = m.aKm * (1.0 - m.e * Math.cos(eccAnomaly));

        double peri = m.argPeriDeg;
        if (m.apsisSign != 0 && m.apsisPeriodYr > 0.0) {
            peri += m.apsisSign * 360.0 / (m.apsisPeriodYr * YEAR_DAYS) * t;
        }
        double node = m.nodeDeg;
        if (m.nodePeriodYr > 0.0) {
            // Los nodos de los satélites regresan lentamente.
            node -= 360.0 / (m.nodePeriodYr * YEAR_DAYS) * t;
        }

        double u = (peri + nu) * DEG;
        double nodeRad = node * DEG;
        double incRad = m.incDeg * DEG;
        double cu = Math.cos(u), su = Math.sin(u);
        double cn = Math.cos(nodeRad), sn = Math.sin(nodeRad);
        double ci = Math.cos(incRad), si = Math.sin(incRad);

        // Coordenadas en el plano de referencia del elemento orbital.
        double x = r * (cn * cu - sn * su * ci);
        double y = r * (sn * cu + cn * su * ci);
        double z = r * (su * si);

        if (m.frame == FRAME_ECLIPTIC) {
            // Eclíptica J2000 -> ecuador J2000.
            return new double[]{x, y * COS_EPS - z * SIN_EPS, y * SIN_EPS + z * COS_EPS};
        }
        // Plano de referencia con polo dado: eje X en la intersección con el ecuador J2000.
        double ra = m.poleRaDeg * DEG, dec = m.poleDecDeg * DEG;
        double px = Math.cos(dec) * Math.cos(ra), py = Math.cos(dec) * Math.sin(ra), pz = Math.sin(dec);
        double xx = -py, xy = px, xz = 0.0;
        double xn = Math.sqrt(xx * xx + xy * xy + xz * xz);
        if (xn < 1e-12) { xx = 1.0; xy = 0.0; xz = 0.0; xn = 1.0; }
        xx /= xn; xy /= xn; xz /= xn;
        // yAxis = pole x xAxis
        double yx = py * xz - pz * xy, yy = pz * xx - px * xz, yz = px * xy - py * xx;
        return new double[]{x * xx + y * yx + z * px, x * xy + y * yy + z * py, x * xz + y * yz + z * pz};
    }

    /** Resuelve la ecuación de Kepler M = E - e sin E (radianes). */
    public static double solveKepler(double meanAnomaly, double e) {
        double E = meanAnomaly;
        for (int i = 0; i < 15; i++) {
            double f = E - e * Math.sin(E) - meanAnomaly;
            double fp = 1.0 - e * Math.cos(E);
            double d = f / fp;
            E -= d;
            if (Math.abs(d) < 1e-12) break;
        }
        return E;
    }
}

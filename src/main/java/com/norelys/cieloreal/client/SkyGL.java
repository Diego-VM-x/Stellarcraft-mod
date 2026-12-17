package com.norelys.cieloreal.client;

import com.norelys.cieloreal.CieloRealMod;
import com.norelys.cieloreal.astronomy.Astro;
import com.norelys.cieloreal.astronomy.ConstellationCatalog;
import com.norelys.cieloreal.astronomy.DeepSkyCatalog;
import com.norelys.cieloreal.astronomy.DsoCutoutCatalog;
import com.norelys.cieloreal.astronomy.Meteors;
import com.norelys.cieloreal.astronomy.SkyPhotometry;
import com.norelys.cieloreal.astronomy.SkySnapshot;
import com.norelys.cieloreal.astronomy.SolarBody;
import com.norelys.cieloreal.astronomy.StarCatalog;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

import java.util.Arrays;
import java.util.List;

/**
 * Raw OpenGL 3.2 sky renderer shared by the Overworld sky mixin, the chart's cupola mode and the planisphere.
 * Background sky dome, stars, deep-sky objects, Milky Way, planets and meteors are CPU-projected / evaluated in a
 * single dynamic VBO with additive blending, which keeps GL state usage minimal (no framebuffers, no depth writes,
 * no interaction with Minecraft's terrain shaders).
 */
public final class SkyGL {
    private static final SkyGL INSTANCE = new SkyGL();
    public static SkyGL get() { return INSTANCE; }
    private static SkyPalette lastPalette;
    /** Palette of the most recent Overworld sky frame, reused to tint terrain fog and clouds to match the horizon. */
    public static SkyPalette lastPalette() { return lastPalette; }

    public static final class Options {
        public boolean stars = true, dso = true, lines = false, milkyway = true, bodies = true, meteors = false, planisphere = false, grid = true, hdMoon = false, scoping = false;
        /** Weather obscuration 0 (clear) .. 1 (full rain/thunder). */
        public double weather = 0.0;
        /** Extra magnitude gain from optical instrument (0.0 = naked human eye, ~2.4 = spyglass, higher for telescopes). */
        public double telescopeMagBoost = 0.0;
        /** Minimum sin(altitude) visible based on observer height above ground (negative when elevated). */
        public double minSinAlt = 0.0;
        /** World light level 0 (night) .. 1 (day), used to dim stars and deep-sky objects in daylight. */
        public double worldLightLevel = 0.0;
    }

    private static final int MW_LON = 72, MW_LAT = 36;
    private static double[][] mwDirs; // J2000 corner directions [lat*(MW_LON+1)+lon]

    private static final String VERT = "#version 150 core\n" +
            "in vec2 aPos; in vec2 aUv; in vec4 aColor; out vec2 vUv; out vec4 vColor;\n" +
            "void main(){ gl_Position = vec4(aPos, 0.0, 1.0); vUv = aUv; vColor = aColor; }\n";
    private static final String FRAG = "#version 150 core\n" +
            "uniform sampler2D uTex; uniform int uMode; uniform vec2 uLightDir; uniform float uLightZ;\n" +
"uniform sampler2D uNormals; uniform sampler2D uHorizonMap; uniform int uHasMaps;\n" +
            "uniform vec3 uCamF, uCamR, uCamU; uniform vec2 uTanXY;\n" +
            "uniform int uBodyKind;\n" +
            "uniform vec3 uZenith, uHorizon, uGround, uWarmCol, uAntiCol;\n" +
            "uniform vec3 uSunDir, uMoonDir, uOcHor, uOcZen, uOcGround;\n" +
            "uniform float uWarmStrength, uAntiStrength, uMoonGlow, uOvercast, uIllum, uDayDim;\n" +
            "in vec2 vUv; in vec4 vColor; out vec4 fragColor;\n" +
            "void main(){\n" +
            "  if (uMode == 0) { fragColor = vColor; }\n" +
            "  else if (uMode == 1) {\n" +
"    vec2 p = vUv * 2.0 - 1.0; float r2 = dot(p, p); if (r2 > 1.0) discard;\n" +
"    // Limb darkening (Allen's Astrophysical Quantities, ch. 14.7): brighter center, darker limb\n" +
"    float cosTheta = sqrt(max(0.0, 1.0 - r2));\n" +
"    float cosTheta2 = cosTheta * cosTheta;\n" +
"    vec3 a0 = vec3(1.0) - vec3(0.848380, 0.937697, 0.981762) - vec3(-0.226989, -0.232935, -0.153026);\n" +
"    vec3 a1 = vec3(0.848380, 0.937697, 0.981762);\n" +
"    vec3 a2 = vec3(-0.226989, -0.232935, -0.153026);\n" +
"    vec3 limbCoef = a0 + a1 * cosTheta + a2 * cosTheta2;\n" +
"    vec3 base = vec3(1.15, 1.05, 0.92);\n" +
"    vec3 col = base * limbCoef * uDayDim;\n" +
"    fragColor = vec4(col, vColor.a);\n" +
"  }\n" +
            "  else if (uMode == 2) {\n" +
            "    vec2 p = vUv * 2.0 - 1.0; float r2 = dot(p, p); if (r2 > 1.0) discard;\n" +
            "    float z = sqrt(max(0.0, 1.0 - r2)); vec3 n = vec3(p.x, p.y, z);\n" +
            "    vec3 L = normalize(vec3(uLightDir.x, uLightDir.y, uLightZ));\n" +
            "    // Moon uses Stellarium spherical selenographic UVs: visible face centred on lon 0, north up.\n" +
            "    vec2 uv;\n" +
            "    if (uBodyKind == 1) uv = vec2(atan(n.x, n.z) / (2.0 * 3.14159265) + 0.5, 0.5 - asin(clamp(n.y, -1.0, 1.0)) / 3.14159265);\n" +
            "    else uv = vec2(vUv.x, 1.0 - vUv.y);\n" +
            "    vec4 t = texture(uTex, uv);\n" +
            "    vec3 pole = vec3(0.0, 1.0, 0.0);\n" +
            "    vec3 nX = normalize(cross(pole, n));\n" +
            "    vec3 nY = cross(n, nX);\n" +
            "    vec3 nb = n;\n" +
            "    if (uBodyKind == 1 && uHasMaps == 1) {\n" +
            "      // Stellarium IS_MOON: tangent-space normal map for real crater relief\n" +
            "      vec3 nm = texture(uNormals, uv).rgb - vec3(0.5);\n" +
            "      nb = normalize(nX * nm.x + nY * nm.y + n * nm.z);\n" +
            "    }\n" +
            "    float lit;\n" +
            "    if (uBodyKind == 1) {\n" +
            "      // Oren-Nayar rough-surface reflectance (very flat full moon, soft realistic terminator)\n" +
            "      float rough = 0.95; float s2 = rough * rough;\n" +
            "      float A = 1.0 - 0.5 * s2 / (s2 + 0.33); float B = 0.45 * s2 / (s2 + 0.09);\n" +
            "      vec3 V = vec3(0.0, 0.0, 1.0);\n" +
            "      float cL = dot(nb, L);\n" +
            "      float cV = max(dot(nb, V), 0.0);\n" +
            "      if (cL > 0.0) {\n" +
            "        float thL = acos(clamp(cL, -1.0, 1.0)); float thV = acos(clamp(cV, -1.0, 1.0));\n" +
            "        float al = max(thL, thV); float be = min(thL, thV);\n" +
            "        float gam = dot(V - nb * cV, L - nb * cL);\n" +
            "        float ON = A + B * max(0.0, gam) * sin(al) * tan(be);\n" +
            "        float c32 = 4.0 * al * be / 9.8696044;\n" +
            "        ON += (1.0 - abs(gam)) * 0.125 * s2 / (s2 + 0.09) * c32 * c32 * tan(0.5 * (al + be));\n" +
            "        float bt = 2.0 * be / 3.14159265;\n" +
            "        ON += (1.0 - gam * bt * bt) * 0.17 * s2 / (s2 + 0.13);\n" +
            "        lit = ON * cL / A;\n" +
            "      } else { lit = 0.0; }\n" +
            "      if (uHasMaps == 1) {\n" +
            "        // Horizon map: terrain shadows in craters near the terminator (N,E,S,W quadrants in RGBA)\n" +
            "        vec4 hm = (texture(uHorizonMap, uv) - 0.5) * 2.0;\n" +
            "        vec4 hs = sign(hm) * hm * hm;\n" +
            "        float sunAz = atan(dot(L, nX), dot(L, nY));\n" +
            "        float sinSun = cL;\n" +
            "        float hl; float hr; float alpha;\n" +
            "        if (sunAz >= 1.5707963) { hl = hs.y; hr = hs.z; alpha = (sunAz - 1.5707963) / 1.5707963; }\n" +
            "        else if (sunAz >= 0.0) { hl = hs.x; hr = hs.y; alpha = sunAz / 1.5707963; }\n" +
            "        else if (sunAz <= -1.5707963) { hl = hs.z; hr = hs.w; alpha = (sunAz + 3.14159265) / 1.5707963; }\n" +
            "        else { hl = hs.w; hr = hs.x; alpha = (sunAz + 1.5707963) / 1.5707963; }\n" +
            "        float el = asin(clamp(hl, -1.0, 1.0));\n" +
            "        el += (asin(clamp(hr, -1.0, 1.0)) - el) * alpha;\n" +
            "        if (sinSun < sin(el)) lit = 0.0;\n" +
            "      }\n" +
            "    } else {\n" +
            "      // Lambert terminator for planets\n" +
            "      lit = max(dot(n, L), 0.0);\n" +
            "    }\n" +
            "    vec3 texLit = pow(max(t.rgb, vec3(0.001)), vec3(0.88));\n" +
            "    float amb = uBodyKind == 1 ? 0.02 : 0.04;\n" +
            "    float gain = uBodyKind == 1 ? 1.05 : 1.6;\n" +
            "    vec3 col = texLit * vColor.rgb * (amb + gain * lit) * uDayDim;\n" +
            "    fragColor = vec4(col, vColor.a);\n" +
            "  } else if (uMode == 3) {\n" +
            "    // Deep-sky cutout: additive over black sky (Stellarium alphaBlend=true), no circular mask or limb darkening.\n" +
            "    vec4 t = texture(uTex, vec2(vUv.x, 1.0 - vUv.y));\n" +
            "    fragColor = vec4(t.rgb * vColor.rgb, 1.0);\n" +
            "  } else if (uMode == 5) {\n" +
            "    vec2 p = vUv * 2.0 - 1.0; float r2 = dot(p, p); if (r2 > 1.0) discard;\n" +
            "    // Sharp pinpoint star without aura or soft halo.\n" +
            "    float core = exp(-r2 * 22.0);\n" +
            "    vec3 col = mix(vColor.rgb, vec3(1.0), core * clamp(vColor.a * 0.75, 0.0, 0.85));\n" +
            "    fragColor = vec4(col * vColor.a * core, 1.0);\n" +
            "  } else if (uMode == 7) {\n" +
            "    vec4 t = texture(uTex, vec2(vUv.x, 1.0 - vUv.y));\n" +
            "    // Human scotopic night vision: strongly desaturated, deep black floor, soft silver-blue dust glow (not astrophotography).\n" +
            "    vec3 mw = max(t.rgb - vec3(0.11), vec3(0.0)) * 1.25;\n" +
            "    mw = pow(max(mw, vec3(0.0001)), vec3(1.55));\n" +
            "    float luma = dot(mw, vec3(0.299, 0.587, 0.114));\n" +
            "    vec3 scotopic = mix(vec3(luma) * vec3(0.84, 0.90, 1.05), mw, 0.24);\n" +
            "    fragColor = vec4(scotopic * vColor.rgb * vColor.a, 1.0);\n" +
            "  } else if (uMode == 6) {\n" +
            "    vec3 d = normalize(uCamF + vUv.x * uTanXY.x * uCamR + vUv.y * uTanXY.y * uCamU);\n" +
            "    float alt = d.z; float h = clamp(alt, 0.0, 1.0);\n" +
            "    vec3 col = mix(uHorizon, uZenith, pow(h, 0.42));\n" +
            "    if (alt < 0.0) col = mix(uHorizon, uGround, smoothstep(0.0, 0.20, -alt));\n" +
            "    float dl = length(d.xy); float sl = length(uSunDir.xy);\n" +
            "    float az = (dl > 1e-4 && sl > 1e-4) ? dot(d.xy / dl, uSunDir.xy / sl) : 0.0;\n" +
            "    float nearHor = exp(-max(alt, 0.0) * 5.0);\n" +
            "    float sunSide = pow(max(az, 0.0), 3.0);\n" +
            "    float sunCore = pow(max(dot(d, uSunDir), 0.0), 14.0);\n" +
            "    float warm = uWarmStrength * (sunSide * nearHor + 0.55 * sunCore);\n" +
            "    float anti = pow(max(-az, 0.0), 2.0) * nearHor;\n" +
            "    if (alt > -0.02) {\n" +
            "      col += uWarmCol * warm + uAntiCol * (uAntiStrength * anti);\n" +
            "      float md = max(dot(d, uMoonDir), 0.0);\n" +
            "      col += vec3(0.35, 0.42, 0.55) * (uMoonGlow * (pow(md, 40.0) * 0.55 + pow(md, 6.0) * 0.08));\n" +
            "    }\n" +
            "    vec3 oc = alt >= 0.0 ? mix(uOcHor, uOcZen, pow(h, 0.60)) : mix(uOcHor, uOcGround, smoothstep(0.0, 0.20, -alt));\n" +
            "    col = mix(col, oc, uOvercast);\n" +
            "    fragColor = vec4(col, 1.0);\n" +
            "  } else {\n" +
            "    vec2 p = vUv * 2.0 - 1.0; float a = exp(-dot(p, p) * 4.5);\n" +
            "    fragColor = vec4(vColor.rgb * vColor.a * a, 1.0);\n" +
            "  }\n" +
            "}\n";

    private int program = 0, vao = 0, vbo = 0;
    private int uMode = -1, uTex = -1, uNormals = -1, uHorizonMap = -1, uHasMaps = -1, uLightDir = -1, uLightZ = -1, uBodyKind = -1, uIllum = -1, uDayDim = -1;
    private int uCamF = -1, uCamR = -1, uCamU = -1, uTanXY = -1;
    private int uZenith = -1, uHorizon = -1, uGround = -1, uWarmCol = -1, uAntiCol = -1;
    private int uSunDir = -1, uMoonDir = -1, uOcHor = -1, uOcZen = -1, uOcGround = -1;
    private int uWarmStrength = -1, uAntiStrength = -1, uMoonGlow = -1, uOvercast = -1;
    private boolean glReady = false, glFailed = false;
    private final MeshBuilder b = new MeshBuilder();
    private final double[] tmp = new double[3];
    private final double[] tmp2 = new double[3];

    private SkyGL() {}

    // ------------------------------------------------------------------ public API
    private boolean drawErrorLogged = false;
    public boolean failed() { return glFailed; }
    public void render(SkySnapshot snap, ChartMath.Proj proj, Options opt) {
        if (glFailed) return;
        if (!glReady && !initGL()) return;
        try {
            drawScene(snap, proj, opt);
        } catch (Throwable t) {
            if (!drawErrorLogged) {
                drawErrorLogged = true;
                CieloRealMod.LOGGER.error("Stellarcraft: error puntual dibujando el cielo", t);
            }
            try { restoreState(); } catch (Throwable ignored) {}
        }
    }

    // ------------------------------------------------------------------ GL setup
    private boolean initGL() {
        try {
            int vs = GL20.glCreateShader(GL20.GL_VERTEX_SHADER);
            GL20.glShaderSource(vs, VERT); GL20.glCompileShader(vs);
            if (GL20.glGetShaderi(vs, GL20.GL_COMPILE_STATUS) == 0) throw new IllegalStateException("Vertex shader: " + GL20.glGetShaderInfoLog(vs));
            int fs = GL20.glCreateShader(GL20.GL_FRAGMENT_SHADER);
            GL20.glShaderSource(fs, FRAG); GL20.glCompileShader(fs);
            if (GL20.glGetShaderi(fs, GL20.GL_COMPILE_STATUS) == 0) throw new IllegalStateException("Fragment shader: " + GL20.glGetShaderInfoLog(fs));
            program = GL20.glCreateProgram();
            GL20.glAttachShader(program, vs); GL20.glAttachShader(program, fs);
            GL20.glBindAttribLocation(program, 0, "aPos");
            GL20.glBindAttribLocation(program, 1, "aUv");
            GL20.glBindAttribLocation(program, 2, "aColor");
            GL30.glBindFragDataLocation(program, 0, "fragColor");
            GL20.glLinkProgram(program);
            if (GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) == 0) throw new IllegalStateException("Link: " + GL20.glGetProgramInfoLog(program));
            GL20.glDeleteShader(vs); GL20.glDeleteShader(fs);
            uMode = GL20.glGetUniformLocation(program, "uMode");
            uBodyKind = GL20.glGetUniformLocation(program, "uBodyKind");
            uIllum = GL20.glGetUniformLocation(program, "uIllum");
            uDayDim = GL20.glGetUniformLocation(program, "uDayDim");
            uTex = GL20.glGetUniformLocation(program, "uTex");
            uNormals = loc("uNormals"); uHorizonMap = loc("uHorizonMap"); uHasMaps = loc("uHasMaps");
            uLightDir = GL20.glGetUniformLocation(program, "uLightDir");
            uLightZ = GL20.glGetUniformLocation(program, "uLightZ");
            uCamF = loc("uCamF"); uCamR = loc("uCamR"); uCamU = loc("uCamU"); uTanXY = loc("uTanXY");
            uZenith = loc("uZenith"); uHorizon = loc("uHorizon"); uGround = loc("uGround");
            uWarmCol = loc("uWarmCol"); uAntiCol = loc("uAntiCol");
            uSunDir = loc("uSunDir"); uMoonDir = loc("uMoonDir");
            uOcHor = loc("uOcHor"); uOcZen = loc("uOcZen"); uOcGround = loc("uOcGround");
            uWarmStrength = loc("uWarmStrength"); uAntiStrength = loc("uAntiStrength");
            uMoonGlow = loc("uMoonGlow"); uOvercast = loc("uOvercast");
            vao = GL30.glGenVertexArrays(); vbo = GL15.glGenBuffers();
            GL30.glBindVertexArray(vao);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vbo);
            int stride = 8 * 4;
            GL20.glEnableVertexAttribArray(0); GL20.glVertexAttribPointer(0, 2, GL11.GL_FLOAT, false, stride, 0L);
            GL20.glEnableVertexAttribArray(1); GL20.glVertexAttribPointer(1, 2, GL11.GL_FLOAT, false, stride, 8L);
            GL20.glEnableVertexAttribArray(2); GL20.glVertexAttribPointer(2, 4, GL11.GL_FLOAT, false, stride, 16L);
            GL30.glBindVertexArray(0); GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
            glReady = true;
            return true;
        } catch (Throwable t) {
            glFailed = true;
            CieloRealMod.LOGGER.error("Cielo Real: no se pudo inicializar OpenGL para el cielo: {}", t.toString());
            return false;
        }
    }
    private int loc(String name) { return GL20.glGetUniformLocation(program, name); }

    private static synchronized void initMilkyWay() {
        if (mwDirs != null) return;
        mwDirs = new double[(MW_LAT + 1) * (MW_LON + 1)][];
        for (int k = 0; k <= MW_LAT; k++) {
            double bb = -Astro.HALF_PI + Math.PI * k / MW_LAT;
            for (int j = 0; j <= MW_LON; j++) {
                double ll = -Math.PI + Astro.TWO_PI * j / MW_LON;
                mwDirs[k * (MW_LON + 1) + j] = Astro.galacticToEqVec(ll, bb);
            }
        }
    }

    // ------------------------------------------------------------------ scene
    private void drawScene(SkySnapshot snap, ChartMath.Proj proj, Options opt) {
        saveState();
        SkyTextures tex = SkyTextures.get();
        tex.ensureLoaded();
        int ph = proj.vpH;
        double pxScale = Astro.clamp(ph / 720.0, 0.65, 2.2);
        boolean planis = opt.planisphere;

        SkyPhotometry.State phot = null;
        SkyPalette pal = null;
        if (!planis) {
            double sunAlt = snap.sunAltDeg();
            double moonAlt = snap.moon == null ? -90.0 : snap.moon.altRad * Astro.RAD2DEG;
            double moonIllum = snap.moon == null ? 0.0 : snap.moon.illumination;
            phot = SkyPhotometry.compute(sunAlt, moonAlt, moonIllum, opt.weather, opt.telescopeMagBoost);
            double[] sunH = snap.sun == null ? null : altAzToH(snap.sun.altRad, snap.sun.azRad);
            double[] moonH = snap.moon == null ? null : altAzToH(snap.moon.altRad, snap.moon.azRad);
            pal = SkyPalette.of(phot, sunH, moonH);
            lastPalette = pal;
        }

        // 1. sky dome (gradient by view direction, twilight glow, Moon glow, overcast) or 2D planisphere base
        if (planis) drawPlanisphereBase(proj, opt, pxScale);
        else drawSkyDome(proj, pal);

        // 2. Milky Way: subtle dark-sky band matching real human night vision; gently fades at extreme telescope zoom to prevent pixelation
        if (opt.milkyway && tex.milkyway() != 0) {
            double zoomFade = proj.mode == 0 ? Astro.clamp((proj.fovDeg - 2.0) / 14.0, 0.18, 1.0) : 1.0;
            double optBoost = Math.min(0.22, opt.telescopeMagBoost * 0.06);
            double mwA = planis ? 0.42 : (0.20 + optBoost) * phot.deepSky * zoomFade;
            if (mwA > 0.015) drawMilkyWay(snap, proj, tex.milkyway(), mwA);
        }

        // 3. stars: gradual by magnitude, atmospheric extinction and twilight limiting magnitude
        if (opt.stars) drawStars(snap, proj, opt, planis ? null : phot, pxScale);

        // 4. deep-sky objects (per-object surface brightness against the current limiting magnitude)
        if (opt.dso) drawDso(snap, proj, opt, pxScale, phot, planis);

        // 5. constellation lines (Carta Celeste only; the Overworld hook never enables them)
        if (opt.lines) {
            double a = planis ? 0.62 : 0.55;
            if (a > 0.03) drawConstellationLines(snap, proj, opt, pxScale, a);
        }

        // 6. Sun, Moon and planets
        if (opt.bodies) drawBodies(snap, proj, opt, tex, pxScale, phot);

        // 7. meteors
        if (opt.meteors && !planis && phot.meteors > 0.02) drawMeteors(snap, proj, pxScale, phot.meteors);

        restoreState();
    }

    // ------------------------------------------------------------------ GL state preservation (raw GL only, RenderSystem cache untouched)
    private boolean prevDepth, prevCull, prevScissor, prevBlend, prevMask;
    private int prevProgram, prevVao, prevTex0, prevVbo, prevActive;
    private int prevBlendSrcRgb, prevBlendDstRgb, prevBlendSrcA, prevBlendDstA;

    private void saveState() {
        prevDepth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        prevCull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        prevScissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        prevBlend = GL11.glIsEnabled(GL11.GL_BLEND);
        prevMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        prevBlendSrcRgb = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB);
        prevBlendDstRgb = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        prevBlendSrcA = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA);
        prevBlendDstA = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        prevProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        prevVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        prevVbo = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        prevActive = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        prevTex0 = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDepthMask(false);
        GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glDisable(GL11.GL_SCISSOR_TEST);
        GL11.glDisable(GL11.GL_BLEND);
    }

    private void restoreState() {
        GL20.glUseProgram(prevProgram);
        GL30.glBindVertexArray(prevVao);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, prevVbo);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, prevTex0);
        GL13.glActiveTexture(prevActive);
        if (prevDepth) GL11.glEnable(GL11.GL_DEPTH_TEST); else GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDepthMask(prevMask);
        if (prevCull) GL11.glEnable(GL11.GL_CULL_FACE); else GL11.glDisable(GL11.GL_CULL_FACE);
        if (prevScissor) GL11.glEnable(GL11.GL_SCISSOR_TEST); else GL11.glDisable(GL11.GL_SCISSOR_TEST);
        GL14.glBlendFuncSeparate(prevBlendSrcRgb, prevBlendDstRgb, prevBlendSrcA, prevBlendDstA);
        if (prevBlend) GL11.glEnable(GL11.GL_BLEND); else GL11.glDisable(GL11.GL_BLEND);
    }

    // ------------------------------------------------------------------ sky dome
    private void drawSkyDome(ChartMath.Proj proj, SkyPalette pal) {
        b.reset();
        addQuad(b, -1f, -1f, 1f, 1f, -1f, -1f, 1f, 1f, 1f, 1f, 1f, 1f);
        GL20.glUseProgram(program);
        GL20.glUniform3f(uCamF, (float) proj.fx, (float) proj.fy, (float) proj.fz);
        GL20.glUniform3f(uCamR, (float) proj.rx, (float) proj.ry, (float) proj.rz);
        GL20.glUniform3f(uCamU, (float) proj.ux, (float) proj.uy, (float) proj.uz);
        GL20.glUniform2f(uTanXY, (float) proj.tanX, (float) proj.tanY);
        GL20.glUniform3f(uZenith, pal.zenith[0], pal.zenith[1], pal.zenith[2]);
        GL20.glUniform3f(uHorizon, pal.horizon[0], pal.horizon[1], pal.horizon[2]);
        GL20.glUniform3f(uGround, pal.ground[0], pal.ground[1], pal.ground[2]);
        GL20.glUniform3f(uWarmCol, pal.warmColor[0], pal.warmColor[1], pal.warmColor[2]);
        GL20.glUniform3f(uAntiCol, pal.antiColor[0], pal.antiColor[1], pal.antiColor[2]);
        GL20.glUniform3f(uSunDir, pal.sunDir[0], pal.sunDir[1], pal.sunDir[2]);
        GL20.glUniform3f(uMoonDir, pal.moonDir[0], pal.moonDir[1], pal.moonDir[2]);
        GL20.glUniform3f(uOcHor, pal.ocHor[0], pal.ocHor[1], pal.ocHor[2]);
        GL20.glUniform3f(uOcZen, pal.ocZen[0], pal.ocZen[1], pal.ocZen[2]);
        GL20.glUniform3f(uOcGround, pal.ocGround[0], pal.ocGround[1], pal.ocGround[2]);
        GL20.glUniform1f(uWarmStrength, pal.warmStrength);
        GL20.glUniform1f(uAntiStrength, pal.antiStrength);
        GL20.glUniform1f(uMoonGlow, pal.moonGlow);
        GL20.glUniform1f(uOvercast, pal.overcast);
        drawBatch(b, 6, 0, false);
    }

    private void drawPlanisphereBase(ChartMath.Proj proj, Options opt, double pxScale) {
        // dark rectangular backdrop
        b.reset();
        addQuad(b, (float)proj.rectX0, (float)proj.rectY0, (float)proj.rectX1, (float)proj.rectY1, 0f, 0f, 1f, 1f, 0.006f, 0.008f, 0.014f, 1f);
        drawBatch(b, 0, 0, false);
        // circular sky dish with radial gradient (additive fan)
        b.reset();
        double cx = proj.pCxNdc, cy = proj.pCyNdc, rx = proj.pR * proj.ndcPerPxX, ry = proj.pR * proj.ndcPerPxY;
        int seg = 96;
        for (int i = 0; i < seg; i++) {
            double a0 = Astro.TWO_PI * i / seg, a1 = Astro.TWO_PI * (i + 1) / seg;
            vertex(b, (float)cx, (float)cy, 0f, 0f, 0.016f, 0.022f, 0.046f, 1f);
            vertex(b, (float)(cx + Math.cos(a0) * rx), (float)(cy + Math.sin(a0) * ry), 0f, 0f, 0.040f, 0.064f, 0.120f, 1f);
            vertex(b, (float)(cx + Math.cos(a1) * rx), (float)(cy + Math.sin(a1) * ry), 0f, 0f, 0.040f, 0.064f, 0.120f, 1f);
        }
        drawBatch(b, 0, 0, true);

        if (opt.grid) {
            b.reset();
            double[] a = new double[3], c = new double[3];
            // altitude rings
            for (int altDeg : new int[]{30, 60}) {
                double alt = Math.toRadians(altDeg);
                int n = 144; boolean hasPrev = false; double pxn = 0, pyn = 0;
                for (int i = 0; i <= n; i++) {
                    double az = Astro.TWO_PI * i / n;
                    double e = Math.cos(alt) * Math.sin(az), nn = Math.cos(alt) * Math.cos(az), uu = Math.sin(alt);
                    if (!proj.project(e, nn, uu, a)) { hasPrev = false; continue; }
                    if (hasPrev) addLineNdc(b, pxn, pyn, a[0], a[1], 1.0 * pxScale, 0.13f, 0.22f, 0.42f, 1f, proj.vpW, proj.vpH);
                    pxn = a[0]; pyn = a[1]; hasPrev = true;
                }
            }
            // azimuth spokes from horizon to zenith
            for (int d = 0; d < 360; d += 30) {
                double az = Math.toRadians(d);
                double e = Math.sin(az), nn = Math.cos(az);
                if (!proj.project(e, nn, 0.0, a)) continue;
                double zx = cx, zy = cy;
                // stop a little before the zenith so spokes do not pile into a blob
                double altStop = Math.toRadians(86.0);
                double es = Math.cos(altStop) * Math.sin(az), ns = Math.cos(altStop) * Math.cos(az), us = Math.sin(altStop);
                proj.project(es, ns, us, c);
                addLineNdc(b, a[0], a[1], c[0], c[1], 1.0 * pxScale, 0.12f, 0.20f, 0.38f, 1f, proj.vpW, proj.vpH);
            }
            // horizon ring
            int n = 220; boolean hasPrev = false; double pxn = 0, pyn = 0;
            for (int i = 0; i <= n; i++) {
                double az = Astro.TWO_PI * i / n;
                if (!proj.project(Math.sin(az), Math.cos(az), 0.0, a)) { hasPrev = false; continue; }
                if (hasPrev) addLineNdc(b, pxn, pyn, a[0], a[1], 2.0 * pxScale, 0.38f, 0.56f, 0.92f, 1f, proj.vpW, proj.vpH);
                pxn = a[0]; pyn = a[1]; hasPrev = true;
            }
            drawBatch(b, 0, 0, true);
        }
    }

    private void drawMilkyWay(SkySnapshot snap, ChartMath.Proj proj, int texture, double alpha) {
        initMilkyWay();
        b.reset();
        double[][] mw = mwDirs;
        double m00 = snap.eqJ2000ToHorizon.get(0, 0), m01 = snap.eqJ2000ToHorizon.get(0, 1), m02 = snap.eqJ2000ToHorizon.get(0, 2);
        double m10 = snap.eqJ2000ToHorizon.get(1, 0), m11 = snap.eqJ2000ToHorizon.get(1, 1), m12 = snap.eqJ2000ToHorizon.get(1, 2);
        double m20 = snap.eqJ2000ToHorizon.get(2, 0), m21 = snap.eqJ2000ToHorizon.get(2, 1), m22 = snap.eqJ2000ToHorizon.get(2, 2);
        float fr = 0.72f, fg = 0.74f, fb = 0.80f, fa = (float) alpha;
        double[] nd = new double[8];
        for (int k = 0; k < MW_LAT; k++) {
            for (int j = 0; j < MW_LON; j++) {
                int[] idx = { k * (MW_LON + 1) + j, k * (MW_LON + 1) + j + 1, (k + 1) * (MW_LON + 1) + j + 1, (k + 1) * (MW_LON + 1) + j };
                boolean ok = true;
                for (int c = 0; c < 4; c++) {
                    double[] d = mw[idx[c]];
                    double e = m00*d[0] + m01*d[1] + m02*d[2], nn = m10*d[0] + m11*d[1] + m12*d[2], uu = m20*d[0] + m21*d[1] + m22*d[2];
                    if (proj.mode == 1) { if (uu < 0.012) { ok = false; break; } }
                    if (!proj.project(e, nn, uu, tmp)) { ok = false; break; }
                    nd[c * 2] = tmp[0]; nd[c * 2 + 1] = tmp[1];
                }
                if (!ok) continue;
                double u0 = 1.0 - (double) j / MW_LON, u1 = 1.0 - (double) (j + 1) / MW_LON;
                double v0 = (double) k / MW_LAT, v1 = (double) (k + 1) / MW_LAT;
                // bl, br, tr / bl, tr, tl
                vertex(b, (float)nd[0], (float)nd[1], (float)u0, (float)v0, fr, fg, fb, fa);
                vertex(b, (float)nd[2], (float)nd[3], (float)u1, (float)v0, fr, fg, fb, fa);
                vertex(b, (float)nd[4], (float)nd[5], (float)u1, (float)v1, fr, fg, fb, fa);
                vertex(b, (float)nd[0], (float)nd[1], (float)u0, (float)v0, fr, fg, fb, fa);
                vertex(b, (float)nd[4], (float)nd[5], (float)u1, (float)v1, fr, fg, fb, fa);
                vertex(b, (float)nd[6], (float)nd[7], (float)u0, (float)v1, fr, fg, fb, fa);
            }
        }
        drawBatch(b, 7, texture, true);
    }

    private void drawStars(SkySnapshot snap, ChartMath.Proj proj, Options opt, SkyPhotometry.State phot, double pxScale) {
        boolean map = proj.mode == 1;
        if (!map && phot == null) return;
        double chartZoomBoost = (opt.lines && !map) ? Astro.clamp((70.0 - proj.fovDeg) / 14.0, 0.0, 4.2) : 0.0;
        double baseLimit = (opt.telescopeMagBoost > 0.01 || chartZoomBoost > 0.01)
                ? phot.effectiveLimit + 0.25 + chartZoomBoost
                : Math.min(SkyPhotometry.WORLD_NAKED_EYE_LIMIT, phot.effectiveLimit + 0.15);
        double cutoff = map ? SkyPhotometry.NAKED_EYE_LIMIT : baseLimit;
        if (cutoff < -2.0) return;
        StarCatalog cat = StarCatalog.get();
        int limit = cat.countBrighterThan(cutoff);
        if (limit <= 0) return;
        List<StarCatalog.Star> stars = cat.stars();
        double dt = snap.yearsSinceJ2000;
        double m00 = snap.eqJ2000ToHorizon.get(0, 0), m01 = snap.eqJ2000ToHorizon.get(0, 1), m02 = snap.eqJ2000ToHorizon.get(0, 2);
        double m10 = snap.eqJ2000ToHorizon.get(1, 0), m11 = snap.eqJ2000ToHorizon.get(1, 1), m12 = snap.eqJ2000ToHorizon.get(1, 2);
        double m20 = snap.eqJ2000ToHorizon.get(2, 0), m21 = snap.eqJ2000ToHorizon.get(2, 1), m22 = snap.eqJ2000ToHorizon.get(2, 2);
        double nx = proj.ndcPerPxX, ny = proj.ndcPerPxY;
        b.reset();
        for (int i = 0; i < limit; i++) {
            StarCatalog.Star st = stars.get(i);
            double bx = st.base[0] + st.pmVec[0] * dt, by = st.base[1] + st.pmVec[1] * dt, bz = st.base[2] + st.pmVec[2] * dt;
            double e = m00*bx + m01*by + m02*bz, nn = m10*bx + m11*by + m12*bz, uu = m20*bx + m21*by + m22*bz;
            if (uu <= (map ? 0.0 : opt.minSinAlt)) continue; // horizon depression aware when elevated
            if (!proj.project(e, nn, uu, tmp)) continue;
            double x = tmp[0], y = tmp[1];
            if (x < -1.1 || x > 1.1 || y < -1.1 || y > 1.1) continue;
            double mag = st.mag;
            double flux;
            if (map) {
                flux = SkyPhotometry.starIntrinsicFlux(mag);
            } else {
                double vis = SkyPhotometry.starVisibility(mag, uu, phot, opt.minSinAlt);
                if (vis <= 0.002) continue;
                flux = SkyPhotometry.starIntrinsicFlux(mag) * vis;
            }
            // Pinpoint stars without aura; compact radius.
            double bright = Astro.clamp((6.8 - mag) / 8.3, 0.0, 1.0);
            double zoomCalm = opt.scoping ? 0.85 : 1.0;
            double half = (1.15 + 2.2 * Math.pow(bright, 1.4)) * pxScale * zoomCalm;
            double rx = half * nx, ry = half * ny;
            // Dim stars when the sky is bright (daylight / moonlight). worldLightLevel: 0 = night, 1 = day.
            double dayDim = 1.0 - opt.worldLightLevel * 0.95;
            float f = (float) (flux * dayDim);
            float a = (float) Astro.clamp((0.38 + 0.62 * Math.pow(bright, 0.85)) * dayDim, 0.0, 1.0);
            addQuad(b, (float)(x - rx), (float)(y - ry), (float)(x + rx), (float)(y + ry), 0f, 0f, 1f, 1f, st.rgb[0] * f, st.rgb[1] * f, st.rgb[2] * f, a);
        }
        drawBatch(b, 5, 0, true);
    }

    private void drawDso(SkySnapshot snap, ChartMath.Proj proj, Options opt, double pxScale, SkyPhotometry.State phot, boolean planis) {
        DeepSkyCatalog cat = DeepSkyCatalog.get();
        DsoCutoutCatalog cuts = DsoCutoutCatalog.get();
        SkyTextures tex = SkyTextures.get();
        double[][] q = new double[4][2];
        double[] out = new double[2];
        double m00 = snap.eqJ2000ToHorizon.get(0, 0), m01 = snap.eqJ2000ToHorizon.get(0, 1), m02 = snap.eqJ2000ToHorizon.get(0, 2);
        double m10 = snap.eqJ2000ToHorizon.get(1, 0), m11 = snap.eqJ2000ToHorizon.get(1, 1), m12 = snap.eqJ2000ToHorizon.get(1, 2);
        double m20 = snap.eqJ2000ToHorizon.get(2, 0), m21 = snap.eqJ2000ToHorizon.get(2, 1), m22 = snap.eqJ2000ToHorizon.get(2, 2);
        double dsoDim = 1.0 - opt.worldLightLevel * 0.98;

        // Pass 1: clean soft marker for small objects / objects without a Stellarium cutout.
        b.reset();
        for (DeepSkyCatalog.Dso d : cat.all()) {
            double bx = d.vec[0], by = d.vec[1], bz = d.vec[2];
            double e = m00*bx + m01*by + m02*bz, nn = m10*bx + m11*by + m12*bz, uu = m20*bx + m21*by + m22*bz;
            if (uu < (planis ? 0.0 : opt.minSinAlt)) continue;
            if (!proj.project(e, nn, uu, out)) continue;
            if (out[0] < -1.15 || out[0] > 1.15 || out[1] < -1.15 || out[1] > 1.15) continue;
            double alpha;
            if (planis || phot == null) {
                alpha = 1.0;
            } else {
                double altDeg = Math.toDegrees(Math.asin(Astro.clamp(uu, -1.0, 1.0)));
                double extMag = 0.6 * SkyPhotometry.EXTINCTION_K * (SkyPhotometry.airmass(Math.max(0.5, altDeg)) - 1.0);
                double areaArcMin2 = (Math.PI / 4.0) * Math.max(0.1, d.majorArcMin) * Math.max(0.1, d.minorArcMin);
                double penalty = areaArcMin2 <= 1.0 ? 0.0 : 1.25 * Math.log10(1.0 + areaArcMin2 / 100.0);
                double contrast = phot.effectiveLimit - (d.mag + penalty + extMag);
                double optFactor = opt.telescopeMagBoost > 0.01 ? Astro.clamp(0.40 + opt.telescopeMagBoost * 0.16, 0.25, 0.95) : 0.16;
                alpha = optFactor * SkyPhotometry.smoothstep(0.15, 1.65, contrast) * phot.skyTransmission;
                if (alpha <= 0.015) continue;
            }
            double rawPx = Math.max(8.0, d.majorArcMin) * (proj.vpH / proj.fovDeg) / 60.0;
            DsoCutoutCatalog.Cutout cutout = cuts.get(d.label);
            boolean photoWillDraw = cutout != null && !planis && proj.mode == 0
                    && (opt.scoping || rawPx >= 5.0) && alpha > 0.015;
            if (photoWillDraw) continue;
            float[] col = d.color();
            double sizePx = planis ? Astro.clamp(2.6 + d.majorArcMin * 0.025, 2.6, 7.0) * pxScale
                                   : Astro.clamp(rawPx * 0.55, 1.7 * pxScale, Math.min(proj.vpH * 0.14, 90.0 * pxScale));
            double inten = Astro.clamp(0.28 + 0.05 * (9.0 - d.mag), 0.12, 0.68) * alpha * dsoDim;
            float dsoDesat = opt.telescopeMagBoost > 0.01 ? 0.55f : 0.22f;
            float luma = 0.299f * col[0] + 0.587f * col[1] + 0.114f * col[2];
            addGlow(b, proj, out[0], out[1], sizePx,
                    (float)((luma + (col[0] - luma) * dsoDesat) * inten),
                    (float)((luma + (col[1] - luma) * dsoDesat) * inten),
                    (float)((luma + (col[2] - luma) * dsoDesat) * inten));
        }
        drawBatch(b, 4, 0, true);

        // Pass 2: Stellarium-style photographic cutouts (worldCoords quads, additive over black sky).
        if (planis || proj.mode != 0) return;
        for (DeepSkyCatalog.Dso d : cat.all()) {
            DsoCutoutCatalog.Cutout cutout = cuts.get(d.label);
            if (cutout == null) continue;
            double rawPx = Math.max(8.0, d.majorArcMin) * (proj.vpH / proj.fovDeg) / 60.0;
            if (!opt.scoping && rawPx < 5.0) continue;
            double alpha = 1.0;
            if (phot != null) {
                double bx = d.vec[0], by = d.vec[1], bz = d.vec[2];
                double nn = m10*bx + m11*by + m12*bz, uu = m20*bx + m21*by + m22*bz;
                if (uu < opt.minSinAlt) continue;
                double altDeg = Math.toDegrees(Math.asin(Astro.clamp(uu, -1.0, 1.0)));
                double extMag = 0.6 * SkyPhotometry.EXTINCTION_K * (SkyPhotometry.airmass(Math.max(0.5, altDeg)) - 1.0);
                double areaArcMin2 = (Math.PI / 4.0) * Math.max(0.1, d.majorArcMin) * Math.max(0.1, d.minorArcMin);
                double penalty = areaArcMin2 <= 1.0 ? 0.0 : 1.25 * Math.log10(1.0 + areaArcMin2 / 100.0);
                double contrast = phot.effectiveLimit - (d.mag + penalty + extMag);
                double optFactor = opt.telescopeMagBoost > 0.01 ? Astro.clamp(0.45 + opt.telescopeMagBoost * 0.16, 0.30, 0.98) : 0.18;
                alpha = optFactor * SkyPhotometry.smoothstep(0.15, 1.65, contrast) * phot.skyTransmission;
                if (alpha <= 0.015) continue;
            }
            boolean ok = true;
            for (int k = 0; k < 4; k++) {
                double ra = Math.toRadians(cutout.worldCoords[k][0]);
                double dec = Math.toRadians(cutout.worldCoords[k][1]);
                double[] v = Astro.raDecToVec(ra, dec);
                double e = m00*v[0] + m01*v[1] + m02*v[2];
                double nn = m10*v[0] + m11*v[1] + m12*v[2];
                double uu = m20*v[0] + m21*v[1] + m22*v[2];
                if (uu <= 0.0 || !proj.project(e, nn, uu, q[k]) || Math.abs(q[k][0]) > 4.0 || Math.abs(q[k][1]) > 4.0) { ok = false; break; }
            }
            if (!ok) continue;
            // True photo colours (no type-colour tint); brightness follows magnitude/zoom/daylight.
            double zoomBright = opt.scoping ? Astro.clamp(0.48 + (70.0 / Math.max(0.5, proj.fovDeg)) * 0.018 + opt.telescopeMagBoost * 0.10, 0.45, 1.35) : 0.35;
            float inten = (float) (Astro.clamp(0.55 + 0.055 * (9.5 - d.mag), 0.28, 1.12) * alpha * zoomBright * dsoDim);
            int dsoTex = tex.dsoCutout(cutout.file);
            b.reset();
            vertex(b, (float)q[0][0], (float)q[0][1], 0f, 0f, inten, inten, inten, 1f);
            vertex(b, (float)q[1][0], (float)q[1][1], 1f, 0f, inten, inten, inten, 1f);
            vertex(b, (float)q[2][0], (float)q[2][1], 1f, 1f, inten, inten, inten, 1f);
            vertex(b, (float)q[0][0], (float)q[0][1], 0f, 0f, inten, inten, inten, 1f);
            vertex(b, (float)q[2][0], (float)q[2][1], 1f, 1f, inten, inten, inten, 1f);
            vertex(b, (float)q[3][0], (float)q[3][1], 0f, 1f, inten, inten, inten, 1f);
            drawBatch(b, 3, dsoTex, true);
        }
    }

    private void drawConstellationLines(SkySnapshot snap, ChartMath.Proj proj, Options opt, double pxScale, double alpha) {
        double m00 = snap.eqJ2000ToHorizon.get(0, 0), m01 = snap.eqJ2000ToHorizon.get(0, 1), m02 = snap.eqJ2000ToHorizon.get(0, 2);
        double m10 = snap.eqJ2000ToHorizon.get(1, 0), m11 = snap.eqJ2000ToHorizon.get(1, 1), m12 = snap.eqJ2000ToHorizon.get(1, 2);
        double m20 = snap.eqJ2000ToHorizon.get(2, 0), m21 = snap.eqJ2000ToHorizon.get(2, 1), m22 = snap.eqJ2000ToHorizon.get(2, 2);
        double[] a = new double[3], c = new double[3];
        b.reset();
        for (ConstellationCatalog.Constellation con : ConstellationCatalog.get().all()) {
            for (double[] line : con.lineVecs) {
                boolean hasPrev = false; double px = 0, py = 0;
                for (int i = 0; i + 2 < line.length; i += 3) {
                    double bx = line[i], by = line[i + 1], bz = line[i + 2];
                    double e = m00*bx + m01*by + m02*bz, nn = m10*bx + m11*by + m12*bz, uu = m20*bx + m21*by + m22*bz;
                    if (uu < 0.0 || !proj.project(e, nn, uu, a)) { hasPrev = false; continue; }
                    if (hasPrev) addLineNdc(b, px, py, a[0], a[1], 1.1 * pxScale, 0.24f * (float)alpha, 0.42f * (float)alpha, 0.88f * (float)alpha, 1f, proj.vpW, proj.vpH);
                    px = a[0]; py = a[1]; hasPrev = true;
                }
            }
        }
        drawBatch(b, 0, 0, true);
    }

    private void drawBodies(SkySnapshot snap, ChartMath.Proj proj, Options opt, SkyTextures tex, double pxScale, SkyPhotometry.State phot) {
        boolean planis = proj.mode == 1;
        double[] sunDir = snap.sun == null ? new double[]{0, 0, 1} : altAzToH(snap.sun.altRad, snap.sun.azRad);

        // Index planets by id for satellite parent lookup + occultation checks.
        java.util.Map<String, SolarBody> byId = new java.util.HashMap<>();
        for (SolarBody body : snap.bodies) byId.put(body.id, body);

        // ------------------------------------------------------------------ Pass 1: point-source glows (all bodies, incl. satellites)
        b.reset();
        for (SolarBody body : snap.bodies) {
            double[] bh = altAzToH(body.altRad, body.azRad);
            if (bh[2] < (planis ? -0.02 : opt.minSinAlt - 0.02)) continue;
            if (!proj.project(bh[0], bh[1], bh[2], tmp)) continue;
            if (tmp[0] < -1.2 || tmp[0] > 1.2 || tmp[1] < -1.2 || tmp[1] > 1.2) continue;
            double vis = bodyVisibility(body, bh[2], phot, planis);
            if (vis <= 0.004) continue;
            float[] tint = bodyTint(body.id);
            if (body.isSun()) {
                // Sun bloom: large glow so it appears bigger without showing surface texture.
                addGlow(b, proj, tmp[0], tmp[1], 60.0 * pxScale, (float)(0.5 * vis), (float)(0.45 * vis), (float)(0.35 * vis));
                addGlow(b, proj, tmp[0], tmp[1], 25.0 * pxScale, (float)(1.2 * vis), (float)(1.0 * vis), (float)(0.8 * vis));
                addGlow(b, proj, tmp[0], tmp[1], 10.0 * pxScale, (float)(1.8 * vis), (float)(1.5 * vis), (float)(1.0 * vis));
            } else if (body.isMoon()) {
                double g = vis * (0.28 + 0.72 * body.illumination);
                addGlow(b, proj, tmp[0], tmp[1], 16.0 * pxScale, (float)(0.26 * g), (float)(0.29 * g), (float)(0.34 * g));
            } else {
                // Point source scaled by magnitude: faint bodies (Urano, Neptuno, satellites) stay tiny/dim.
                double gs = Astro.clamp((3.4 - body.magnitude) * 1.45, 1.0, 9.5) * pxScale;
                double inten = Astro.clamp(0.10 + 0.14 * (2.6 - body.magnitude), 0.0, 1.0) * vis;
                addGlow(b, proj, tmp[0], tmp[1], gs, (float)(tint[0] * inten), (float)(tint[1] * inten), (float)(tint[2] * inten));
            }
        }
        drawBatch(b, 4, 0, true);

        if (planis) return; // the planisphere is schematic: glows only

        // ------------------------------------------------------------------ Pass 2: resolved disks only (real angular size, no artificial floor)
        for (SolarBody body : snap.bodies) {
            // Satélites: ocultación tras el disco del planeta padre.
            if (body.isSatellite()) {
                SolarBody parent = byId.get(body.parentId());
                if (parent != null) {
                    double sep = angularSeparation(body.altRad, body.azRad, parent.altRad, parent.azRad);
                    if (sep < Math.toRadians(parent.angularRadiusDeg)) continue; // ocultado por el disco del padre
                }
            }
            double[] bh = altAzToH(body.altRad, body.azRad);
            if (bh[2] < opt.minSinAlt - 0.02) continue;
            if (!proj.project(bh[0], bh[1], bh[2], tmp)) continue;
            double vis = bodyVisibility(body, bh[2], phot, false);
            if (vis <= 0.004) continue;
            // Real angular size: no ×8.5, no mínimo de disco grande. Un cuerpo no resuelto (<1 px) ya se dibujó como punto en Pass 1.
            double angScale = (body.isSun() || body.isMoon()) ? 3.2 : 1.0;
            double radiusPx = body.angularRadiusDeg * angScale / proj.fovDeg * proj.vpH;
            if (radiusPx < 1.0) continue; // no resuelto a esta ampliación: solo punto (ya en Pass 1)
            double margin = 1.15 + radiusPx * Math.max(proj.ndcPerPxX, proj.ndcPerPxY);
            if (tmp[0] < -margin || tmp[0] > margin || tmp[1] < -margin || tmp[1] > margin) continue;
            int texture;
            float cr = 1f, cg = 1f, cb = 1f;
            if (body.isMoon()) texture = tex.moonTexture(opt.hdMoon);
            else if (body.isSun()) { texture = tex.body("sun"); cr = 1.15f; cg = 1.05f; cb = 0.92f; }
            else {
                texture = tex.body(body.id);
                if (texture == 0) {
                    texture = tex.white();
                    float[] t = bodyTint(body.id); cr = t[0]; cg = t[1]; cb = t[2];
                }
            }
            if (texture == 0) texture = tex.white();
            float bri = (float) Math.min(1.15, vis);
            cr *= bri; cg *= bri; cb *= bri;
            float lx, ly, lz;
            if (body.isSun()) { lx = 0f; ly = 0f; lz = 1f; }
            else {
                // Body-centred tangent frame: phase depends strictly on Sun/body geometry for the date, NEVER on camera angle!
                double[] zenithRef = Math.abs(bh[2]) < 0.98 ? new double[]{0, 0, 1} : new double[]{0, 1, 0};
                double[] bodyRight = Astro.normalize(Astro.cross(bh, zenithRef));
                double[] bodyUp = Astro.cross(bodyRight, bh);
                double cosE = Astro.clamp(Astro.dot(sunDir, bh), -1.0, 1.0);
                double[] tang = Astro.sub(sunDir, Astro.scale(bh, cosE));
                double tn = Astro.norm(tang);
                if (tn < 1e-7) tang = bodyRight; else tang = Astro.scale(tang, 1.0 / tn);
                double alpha = Math.toRadians(body.phaseAngleDeg);
                double[] L = Astro.add(Astro.scale(bh, -Math.cos(alpha)), Astro.scale(tang, Math.sin(alpha)));
                lx = (float) Astro.dot(L, bodyRight);
                ly = (float) Astro.dot(L, bodyUp);
                lz = (float) (-Astro.dot(L, bh));
            }
            if ("saturn".equals(body.id) && radiusPx >= 3.5 * pxScale) {
                drawSaturnRings(tmp[0], tmp[1], radiusPx, body.ringTiltDeg, tex.saturnRing(), bri, proj);
            }
            // Set body rendering uniforms (phase, daylight dimming)
            GL20.glUseProgram(program);
            GL20.glUniform1i(uMode, body.isSun() ? 1 : 2);
            GL20.glUniform1i(uBodyKind, body.isMoon() ? 1 : (body.isSun() ? 0 : 2));
            GL20.glUniform1i(uTex, 0);
            GL20.glUniform2f(uLightDir, lx, ly);
            GL20.glUniform1f(uLightZ, lz);
            GL20.glUniform1f(uIllum, (float) body.illumination);
            GL20.glUniform1f(uDayDim, (float) (1.0 - opt.worldLightLevel * 0.95));
            // Lunar relief maps: normal map + horizon (terrain shadow) map on units 1 and 2, like Stellarium.
            boolean moonMaps = body.isMoon() && tex.moonNormals() != 0 && tex.moonHorizon() != 0;
            GL20.glUniform1i(uHasMaps, moonMaps ? 1 : 0);
            if (moonMaps) {
                GL13.glActiveTexture(GL13.GL_TEXTURE1);
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, tex.moonNormals());
                GL20.glUniform1i(uNormals, 1);
                GL13.glActiveTexture(GL13.GL_TEXTURE2);
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, tex.moonHorizon());
                GL20.glUniform1i(uHorizonMap, 2);
                GL13.glActiveTexture(GL13.GL_TEXTURE0);
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
            }
            // Venus y Mercurio solo muestran disco con fases por telescopio (scoping).
            // A visión normal son demasiado pequeños para apreciar fases; solo brillan como puntos.
            boolean showPhaseDisk = opt.scoping || !("venus".equals(body.id) || "mercury".equals(body.id));
            if (showPhaseDisk) {
                drawDisk(tmp[0], tmp[1], radiusPx, texture, cr, cg, cb, lx, ly, lz, proj, pxScale, body.isMoon());
            }
        }
    }

    /** Angular separation between two horizontal directions (great-circle, radians). */
    private static double angularSeparation(double a1, double z1, double a2, double z2) {
        double c = Math.sin(a1) * Math.sin(a2) + Math.cos(a1) * Math.cos(a2) * Math.cos(z1 - z2);
        return Math.acos(Astro.clamp(c, -1.0, 1.0));
    }

    private void drawSaturnRings(double nx, double ny, double radiusPx, double ringTiltDeg, int ringTex, float bri, ChartMath.Proj proj) {
        if (ringTex == 0) return;
        double outerRx = radiusPx * 2.38 * proj.ndcPerPxX;
        double tilt = Math.max(0.16, Math.abs(Math.sin(Math.toRadians(ringTiltDeg))));
        double outerRy = radiusPx * 2.38 * tilt * proj.ndcPerPxY;
        double angle = Math.toRadians(22.0);
        double ca = Math.cos(angle), sa = Math.sin(angle);
        int seg = 48;
        b.reset();
        for (int i = 0; i < seg; i++) {
            double t0 = Astro.TWO_PI * i / seg, t1 = Astro.TWO_PI * (i + 1) / seg;
            double c0 = Math.cos(t0), s0 = Math.sin(t0), c1 = Math.cos(t1), s1 = Math.sin(t1);
            double inner = 0.52;
            float cr = 0.92f * bri, cg = 0.86f * bri, cb = 0.74f * bri, a = 0.82f;
            float x0i = (float)(nx + (c0 * inner * ca - s0 * inner * sa) * outerRx);
            float y0i = (float)(ny + (c0 * inner * sa + s0 * inner * ca) * outerRy);
            float x0o = (float)(nx + (c0 * ca - s0 * sa) * outerRx);
            float y0o = (float)(ny + (c0 * sa + s0 * ca) * outerRy);
            float x1i = (float)(nx + (c1 * inner * ca - s1 * inner * sa) * outerRx);
            float y1i = (float)(ny + (c1 * inner * sa + s1 * inner * ca) * outerRy);
            float x1o = (float)(nx + (c1 * ca - s1 * sa) * outerRx);
            float y1o = (float)(ny + (c1 * sa + s1 * ca) * outerRy);
            vertex(b, x0i, y0i, 0f, 0.5f, cr, cg, cb, a);
            vertex(b, x0o, y0o, 1f, 0.5f, cr, cg, cb, a);
            vertex(b, x1o, y1o, 1f, 0.5f, cr, cg, cb, a);
            vertex(b, x0i, y0i, 0f, 0.5f, cr, cg, cb, a);
            vertex(b, x1o, y1o, 1f, 0.5f, cr, cg, cb, a);
            vertex(b, x1i, y1i, 0f, 0.5f, cr, cg, cb, a);
        }
        drawBatchAlpha(b, 1, ringTex);
    }

    /** Visibility of a Solar System body: always for the planisphere; otherwise moonlight/twilight/weather/extinction.
     *  Point-source bodies (planets, satellites) use {@link SkyPhotometry.State#effectiveLimit} so optical gain
     *  (telescope) actually helps reveal them; Urano/Neptuno/satélites tenue quedan bajo el límite a simple vista.
     */
    private static double bodyVisibility(SolarBody body, double sinAlt, SkyPhotometry.State phot, boolean planis) {
        if (planis || phot == null) return 1.012345;
        double altDeg = Math.toDegrees(Math.asin(Astro.clamp(sinAlt, -1.0, 1.0)));
        double x = SkyPhotometry.airmass(Math.max(0.0, altDeg));
        double extMag = 0.11 * (x - 1.0);
        double trans = Astro.clamp(Math.pow(10.0, -0.4 * extMag), 0.08, 1.0);
        if (body.isSun()) return trans * (1.0 - 0.90 * phot.overcast);
        if (body.isMoon()) {
            double clear = Math.max(0.18, trans) * (1.0 - 0.86 * phot.overcast);
            return clear * (0.55 + 0.45 * (1.0 - phot.day));
        }
        double contrast = phot.effectiveLimit - (body.magnitude + extMag);
        double vis = SkyPhotometry.smoothstep(-0.25, 0.95, contrast);
        return vis * trans * phot.skyTransmission;
    }

    private static double[] altAzToH(double altRad, double azRad) {
        double ca = Math.cos(altRad);
        return new double[]{ ca * Math.sin(azRad), ca * Math.cos(azRad), Math.sin(altRad) };
    }

    private static float[] bodyTint(String id) {
        switch (id) {
            case "sun": return new float[]{1.0f, 0.93f, 0.78f};
            case "moon": return new float[]{0.88f, 0.92f, 1.0f};
            case "mercury": return new float[]{0.82f, 0.80f, 0.76f};
            case "venus": return new float[]{1.0f, 0.96f, 0.86f};
            case "mars": return new float[]{1.0f, 0.62f, 0.42f};
            case "jupiter": return new float[]{1.0f, 0.92f, 0.78f};
            case "saturn": return new float[]{1.0f, 0.90f, 0.68f};
            case "uranus": return new float[]{0.68f, 0.95f, 1.0f};
            case "neptune": return new float[]{0.48f, 0.65f, 1.0f};
            case "pluto": return new float[]{0.82f, 0.72f, 0.64f};
            default: return new float[]{0.9f, 0.9f, 0.9f};
        }
    }

    private void drawDisk(double nx, double ny, double radiusPx, int texture, float cr, float cg, float cb, float lx, float ly, float lz, ChartMath.Proj proj, double pxScale, boolean alphaBlend) {
        double rx = radiusPx * proj.ndcPerPxX, ry = radiusPx * proj.ndcPerPxY;
        b.reset();
        addQuad(b, (float)(nx - rx), (float)(ny - ry), (float)(nx + rx), (float)(ny + ry), 0f, 0f, 1f, 1f, cr, cg, cb, 1f);
        if (b.count == 0) return;
        GL20.glUseProgram(program);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        GL11.glEnable(GL11.GL_BLEND);
        if (alphaBlend) GL14.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        else GL14.glBlendFunc(GL11.GL_ONE, GL11.GL_ONE);
        GL30.glBindVertexArray(vao);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vbo);
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, Arrays.copyOf(b.data, b.count * 8), GL15.GL_DYNAMIC_DRAW);
        GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, b.count);
    }

    private void drawBatchAlpha(MeshBuilder mb, int mode, int texture) {
        if (mb.count == 0) return;
        GL20.glUseProgram(program);
        GL20.glUniform1i(uMode, mode);
        GL20.glUniform1i(uTex, 0);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        GL11.glEnable(GL11.GL_BLEND);
        GL14.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL30.glBindVertexArray(vao);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vbo);
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, Arrays.copyOf(mb.data, mb.count * 8), GL15.GL_DYNAMIC_DRAW);
        GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, mb.count);
    }

    private void drawMeteors(SkySnapshot snap, ChartMath.Proj proj, double pxScale, double factor) {
        double tSec = snap.instant.toEpochMilli() / 1000.0;
        List<Meteors.Streak> streaks = Meteors.streaks(snap, tSec, factor);
        if (streaks.isEmpty()) return;
        b.reset();
        double[] a = new double[3];
        for (Meteors.Streak s : streaks) {
            if (!proj.project(s.tail[0], s.tail[1], s.tail[2], a)) continue;
            double tx = a[0], ty = a[1];
            if (tx < -1.15 || tx > 1.15 || ty < -1.15 || ty > 1.15) continue;
            if (!proj.project(s.head[0], s.head[1], s.head[2], a)) continue;
            if (a[0] < -1.15 || a[0] > 1.15 || a[1] < -1.15 || a[1] > 1.15) continue;
            float br = s.brightness * (float) (0.35 + 0.18 * factor);
            addLineNdc(b, tx, ty, a[0], a[1], 0.95 * pxScale, s.r * br, s.g * br, s.b * br, 1f, proj.vpW, proj.vpH);
        }
        drawBatch(b, 0, 0, true);
    }

    // ------------------------------------------------------------------ batches
    private void drawBatch(MeshBuilder mb, int mode, int texture, boolean additive) {
        if (mb.count == 0) return;
        GL20.glUseProgram(program);
        GL20.glUniform1i(uMode, mode);
        GL20.glUniform1i(uTex, 0);
        GL20.glUniform2f(uLightDir, 0f, 0f);
        GL20.glUniform1f(uLightZ, 1f);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        if (additive) { GL11.glEnable(GL11.GL_BLEND); GL14.glBlendFunc(GL11.GL_ONE, GL11.GL_ONE); }
        else { GL11.glDisable(GL11.GL_BLEND); }
        GL30.glBindVertexArray(vao);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vbo);
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, Arrays.copyOf(mb.data, mb.count * 8), GL15.GL_DYNAMIC_DRAW);
        GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, mb.count);
    }

    private static void vertex(MeshBuilder mb, float x, float y, float u, float v, float r, float g, float bl, float a) {
        mb.ensure(1);
        int o = mb.count * 8;
        mb.data[o] = x; mb.data[o + 1] = y; mb.data[o + 2] = u; mb.data[o + 3] = v;
        mb.data[o + 4] = r; mb.data[o + 5] = g; mb.data[o + 6] = bl; mb.data[o + 7] = a;
        mb.count++;
    }
    private static void addQuad(MeshBuilder mb, float x0, float y0, float x1, float y1, float u0, float v0, float u1, float v1, float r, float g, float bl, float a) {
        mb.ensure(6);
        vertex(mb, x0, y0, u0, v0, r, g, bl, a); vertex(mb, x1, y0, u1, v0, r, g, bl, a); vertex(mb, x1, y1, u1, v1, r, g, bl, a);
        vertex(mb, x0, y0, u0, v0, r, g, bl, a); vertex(mb, x1, y1, u1, v1, r, g, bl, a); vertex(mb, x0, y1, u0, v1, r, g, bl, a);
    }
    private static void addGlow(MeshBuilder mb, ChartMath.Proj proj, double nx, double ny, double sizePx, float r, float g, float bl) {
        double rx = sizePx * proj.ndcPerPxX, ry = sizePx * proj.ndcPerPxY;
        addQuad(mb, (float)(nx - rx), (float)(ny - ry), (float)(nx + rx), (float)(ny + ry), 0f, 0f, 1f, 1f, r, g, bl, 1f);
    }
    private static void addLineNdc(MeshBuilder mb, double x0, double y0, double x1, double y1, double thickPx, float r, float g, float bl, float a, int vpW, int vpH) {
        double dx = (x1 - x0) * vpW, dy = (y1 - y0) * vpH;
        double len = Math.hypot(dx, dy);
        if (len < 1e-6) return;
        double nx = (-dy / len) * thickPx * 0.5 * 2.0 / vpW;
        double ny = (dx / len) * thickPx * 0.5 * 2.0 / vpH;
        mb.ensure(6);
        vertex(mb, (float)(x0 + nx), (float)(y0 + ny), 0f, 0f, r, g, bl, a);
        vertex(mb, (float)(x1 + nx), (float)(y1 + ny), 0f, 0f, r, g, bl, a);
        vertex(mb, (float)(x1 - nx), (float)(y1 - ny), 0f, 0f, r, g, bl, a);
        vertex(mb, (float)(x0 + nx), (float)(y0 + ny), 0f, 0f, r, g, bl, a);
        vertex(mb, (float)(x1 - nx), (float)(y1 - ny), 0f, 0f, r, g, bl, a);
        vertex(mb, (float)(x0 - nx), (float)(y0 - ny), 0f, 0f, r, g, bl, a);
    }

    private static final class MeshBuilder {
        float[] data = new float[8192 * 8];
        int count = 0;
        void reset() { count = 0; }
        void ensure(int extra) {
            int need = (count + extra) * 8;
            if (need > data.length) {
                int cap = data.length;
                while (cap < need) cap *= 2;
                data = Arrays.copyOf(data, cap);
            }
        }
    }
}

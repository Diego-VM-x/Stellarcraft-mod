package com.norelys.cieloreal.client;

import com.norelys.cieloreal.astronomy.Astro;

/** Shared projections: perspective for the world sky and chart cupola, azimuthal equidistant planisphere for the map. */
public final class ChartMath {
    private ChartMath() {}

    public static final class Planis {
        public final double x, y, w, h, cx, cy, R;
        public Planis(double x, double y, double w, double h) {
            double margin = 22.0;
            this.x = x; this.y = y; this.w = w; this.h = h;
            this.cx = x + w / 2.0; this.cy = y + h / 2.0;
            this.R = Math.max(20.0, Math.min(w, h) / 2.0 - margin);
        }
        public double[] toGui(double altRad, double azRad) {
            double r = (Astro.HALF_PI - altRad) / Astro.HALF_PI * R;
            return new double[]{cx - r * Math.sin(azRad), cy - r * Math.cos(azRad)};
        }
        /** Screen point -> {alt, az}; null outside the horizon circle. */
        public double[] fromGui(double mx, double my) {
            double dx = mx - cx, dy = my - cy; // dx right (west in this orientation), dy down
            double r = Math.hypot(dx, dy);
            if (r > R) return null;
            double az = Math.atan2(-dx, -dy); // az from North toward East, East is left
            az = Astro.norm2pi(az);
            double alt = Astro.HALF_PI * (1.0 - r / R);
            return new double[]{alt, az};
        }
    }

    /** Projection object. mode 0 = pinhole perspective, mode 1 = planisphere. */
    public static final class Proj {
        public final int mode;
        // perspective basis
        public final double fx, fy, fz, rx, ry, rz, ux, uy, uz, tanX, tanY;
        public final double[] fwd, right, up;
        // planisphere
        public final double pCxNdc, pCyNdc, pR, ndcPerPxX, ndcPerPxY;
        /** NDC bounds of the rectangular planisphere viewport (left, bottom, right, top). */
        public double rectX0, rectY0, rectX1, rectY1;
        // virtual viewport size used for pixel-sized quads
        public final int vpW, vpH;
        public final double fovDeg;

        private Proj(int mode, double[] fwd, double[] right, double[] up, double fovDeg, int vpW, int vpH,
                     double pCxNdc, double pCyNdc, double pR) {
            this.mode = mode; this.fwd = fwd; this.right = right; this.up = up; this.vpW = vpW; this.vpH = vpH; this.fovDeg = fovDeg;
            this.fx=fwd[0]; this.fy=fwd[1]; this.fz=fwd[2];
            this.rx=right[0]; this.ry=right[1]; this.rz=right[2];
            this.ux=up[0]; this.uy=up[1]; this.uz=up[2];
            double aspect = (double) vpW / Math.max(1, vpH);
            this.tanY = Math.tan(Math.toRadians(fovDeg) * 0.5);
            this.tanX = tanY * aspect;
            this.pCxNdc = pCxNdc; this.pCyNdc = pCyNdc; this.pR = pR;
            this.ndcPerPxX = 2.0 / vpW; this.ndcPerPxY = 2.0 / vpH;
        }

        public static Proj perspective(double altDeg, double azDeg, double fovDeg, int vpW, int vpH) {
            double alt = Math.toRadians(altDeg), az = Math.toRadians(azDeg);
            double ca = Math.cos(alt), sa = Math.sin(alt), cz = Math.cos(az), sz = Math.sin(az);
            double[] f = {ca * sz, ca * cz, sa};
            double[] u = {-sa * sz, -sa * cz, ca};
            return fromForwardUp(f, u, fovDeg, vpW, vpH);
        }
        /** forward and up are horizontal (East, North, Up) vectors. */
        public static Proj fromForwardUp(double[] f, double[] u, double fovDeg, int vpW, int vpH) {
            f = Astro.normalize(f);
            double[] r = Astro.normalize(Astro.cross(f, u));
            double[] ua = Astro.cross(r, f);
            return new Proj(0, f, r, ua, fovDeg, vpW, vpH, 0, 0, 0);
        }
        public static Proj cupola(double altRad, double azRad, double fovDeg, int vpW, int vpH) {
            return perspective(altRad * Astro.RAD2DEG, azRad * Astro.RAD2DEG, fovDeg, vpW, vpH);
        }
        public static Proj planisphere(Planis p, int guiW, int guiH) {
            double cxNdc = (p.cx / guiW) * 2.0 - 1.0;
            double cyNdc = 1.0 - (p.cy / guiH) * 2.0;
            Proj pr = new Proj(1, new double[]{0,1,0}, new double[]{1,0,0}, new double[]{0,0,1}, 70.0, guiW, guiH, cxNdc, cyNdc, p.R);
            pr.rectX0 = (p.x / guiW) * 2.0 - 1.0; pr.rectX1 = ((p.x + p.w) / guiW) * 2.0 - 1.0;
            pr.rectY1 = 1.0 - (p.y / guiH) * 2.0; pr.rectY0 = 1.0 - ((p.y + p.h) / guiH) * 2.0;
            return pr;
        }

        public boolean project(double e, double n, double u, double[] out) {
            if (mode == 0) {
                double z = e * fx + n * fy + u * fz;
                if (z <= 0.02) return false;
                out[0] = (e * rx + n * ry + u * rz) / z / tanX;
                out[1] = (e * ux + n * uy + u * uz) / z / tanY;
                return true;
            }
            double alt = Math.asin(Astro.clamp(u, -1.0, 1.0));
            if (alt < 0.0) return false;
            double r = (Astro.HALF_PI - alt) / Astro.HALF_PI * pR;
            double az = Math.atan2(e, n);
            double dx = -r * Math.sin(az), dy = r * Math.cos(az); // pixel offsets from chart centre
            out[0] = pCxNdc + dx * ndcPerPxX;
            out[1] = pCyNdc - dy * ndcPerPxY;
            return true;
        }

        /** Converts NDC output of project() to GUI-space coordinates for labels and picking. */
        public double[] ndcToGui(double nx, double ny, double viewX, double viewY, double viewW, double viewH) {
            return new double[]{viewX + (nx * 0.5 + 0.5) * viewW, viewY + (0.5 - ny * 0.5) * viewH};
        }
    }
}

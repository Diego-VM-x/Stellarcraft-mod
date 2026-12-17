package com.norelys.cieloreal.astronomy;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Verifies the physical German equatorial mount kinematics: coordinate conversions, slew ramp and sidereal tracking. */
class MountKinematicsTest {

    @Test
    void altAzToEqRoundTripMatchesTimeUtil() {
        double[] lats = {-60.0, -33.9, 0.0, 19.4, 45.0, 70.0};
        double[] lsts = {0.0, 1.3, 4.2, Math.PI, 5.5};
        double[] ras = {0.2, 1.7, 3.0, 4.9, 6.1};
        double[] decs = {-75.0, -30.0, 0.0, 40.0, 80.0};
        for (double latDeg : lats) {
            double lat = Math.toRadians(latDeg);
            for (double lst : lsts) {
                for (double ra : ras) {
                    for (double decDeg : decs) {
                        double dec = Math.toRadians(decDeg);
                        double[] altAz = TimeUtil.altAz(ra, dec, lat, lst);
                        double[] hd = MountKinematics.altAzToEq(altAz[0], altAz[1], lat);
                        double expectedH = Astro.wrapPi(lst - ra);
                        assertEquals(expectedH, Astro.wrapPi(hd[0]), 1e-10, "hour angle");
                        assertEquals(dec, hd[1], 1e-10, "declination");

                        double[] back = MountKinematics.eqToAltAz(hd[0], hd[1], lat);
                        assertEquals(altAz[0], back[0], 1e-10, "altitude round trip");
                        assertEquals(Astro.norm2pi(altAz[1]), Astro.norm2pi(back[1]), 1e-10, "azimuth round trip");
                    }
                }
            }
        }
    }

    @Test
    void axisDirectionIsUnitAndMatchesAltAz() {
        double lat = Math.toRadians(43.4);
        for (double h : new double[]{-90, -30, 0, 45, 120, 250}) {
            for (double dec : new double[]{-60, -10, 0, 35, 85}) {
                double[] v = MountKinematics.axisDirection(h, dec, lat);
                double len = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
                assertEquals(1.0, len, 1e-12);
                double[] aa = MountKinematics.eqToAltAz(Math.toRadians(h), Math.toRadians(dec), lat);
                double ca = Math.cos(aa[0]);
                assertEquals(ca * Math.sin(aa[1]), v[0], 1e-12);
                assertEquals(ca * Math.cos(aa[1]), v[1], 1e-12);
                assertEquals(Math.sin(aa[0]), v[2], 1e-12);
            }
        }
    }

    @Test
    void slewRespectsRateAndSettlesWithoutOvershoot() {
        double dt = 0.02;
        double[] vel = new double[1];
        double pos = 0.0;
        double target = 100.0;
        double maxSpeed = 0.0;
        double seconds = 0.0;
        boolean settled = false;
        for (int i = 0; i < 6000; i++) {
            double next = MountKinematics.stepSlewAxis(pos, target - pos, vel[0], dt, vel);
            maxSpeed = Math.max(maxSpeed, Math.abs(vel[0]));
            assertTrue(next >= pos - 1e-9 && next <= target + 1e-9, "no overshoot");
            assertTrue(Math.abs(vel[0]) <= MountKinematics.SLEW_RATE_DEG_PER_SEC + 1e-9, "speed capped");
            pos = next;
            seconds += dt;
            if (Math.abs(target - pos) < 1e-9 && vel[0] == 0.0) { settled = true; break; }
        }
        assertTrue(settled, "slew settles");
        assertEquals(target, pos, 1e-6, "settles exactly on target");
        assertEquals(0.0, vel[0], 1e-12, "velocity zero at rest");
        assertEquals(MountKinematics.SLEW_RATE_DEG_PER_SEC, maxSpeed, 1e-3, "peak slew rate matches realistic GEM");
        // 100 deg at 3.5 deg/s = 28.57 s plus ~2.4 s ramp; allow the discrete braking margin.
        assertTrue(seconds > 29.0 && seconds < 35.0, "slew duration plausible: " + seconds);
        assertEquals(3.5, MountKinematics.SLEW_RATE_DEG_PER_SEC, 1e-12);
    }

    @Test
    void slewRampStartsAndStopsSmoothly() {
        double dt = 0.05;
        double[] vel = new double[1];
        double pos = 0.0;
        double target = 2.0;
        double firstStep = MountKinematics.stepSlewAxis(pos, target, 0.0, dt, vel) - pos;
        assertTrue(firstStep > 0.0 && firstStep < 0.01, "no instant jump, first step=" + firstStep);
        for (int i = 0; i < 400; i++) {
            pos = MountKinematics.stepSlewAxis(pos, target - pos, vel[0], dt, vel);
        }
        assertEquals(target, pos, 1e-6);
        assertEquals(0.0, vel[0], 1e-12);
    }

    @Test
    void siderealTrackingFollowsStarAtFifteenArcsecPerSecond() {
        double ra = Math.toRadians(120.0);
        double lst0 = Math.toRadians(90.0);
        double dt = 0.05;
        double haDeg = MountKinematics.norm360(Math.toDegrees(lst0 - ra));
        double decDeg = 22.0;
        double simSeconds = 600.0;
        int steps = (int) Math.round(simSeconds / dt);
        double startHa = haDeg;
        for (int i = 0; i < steps; i++) {
            double lst = lst0 + Math.toRadians(MountKinematics.SIDEREAL_RATE_DEG_PER_SEC * (i + 1) * dt);
            double targetHa = MountKinematics.norm360(Math.toDegrees(Astro.wrapPi(lst - ra)));
            double err = MountKinematics.wrap180(targetHa - haDeg);
            haDeg = MountKinematics.norm360(MountKinematics.stepTrackAxis(
                    haDeg, err, dt, MountKinematics.TRACK_MAX_RATE_DEG_PER_SEC));
            double errDec = 22.0 - decDeg;
            decDeg = MountKinematics.stepTrackAxis(decDeg, errDec, dt, MountKinematics.TRACK_MAX_RATE_DEG_PER_SEC);
            assertTrue(Math.abs(MountKinematics.wrap180(targetHa - haDeg)) < MountKinematics.SETTLE_DEG);
        }
        double moved = MountKinematics.wrap180(haDeg - startHa);
        double expected = MountKinematics.SIDEREAL_RATE_DEG_PER_SEC * simSeconds;
        assertTrue(moved > 0.0, "hour angle advances westward");
        assertEquals(expected, moved, expected * 0.002, "tracks at sidereal rate: deg=" + moved);
        assertEquals(15.041, MountKinematics.SIDEREAL_RATE_DEG_PER_SEC * 3600.0, 0.001);
    }

    @Test
    void trackingNeverJumpsOnLargeError() {
        double dt = 0.05;
        double cur = 10.0;
        double next = MountKinematics.stepTrackAxis(cur, 120.0, dt, MountKinematics.TRACK_MAX_RATE_DEG_PER_SEC);
        double maxStep = MountKinematics.TRACK_MAX_RATE_DEG_PER_SEC * dt;
        assertEquals(cur + maxStep, next, 1e-12, "bounded corrective speed");
    }

    @Test
    void tubeDirectionStaysContinuousDuringGoto() {
        double lat = Math.toRadians(40.0);
        double[] start = MountKinematics.altAzToEq(Math.toRadians(25.0), Math.toRadians(30.0), lat);
        double[] end = MountKinematics.altAzToEq(Math.toRadians(65.0), Math.toRadians(210.0), lat);
        double curRa = MountKinematics.norm360(Math.toDegrees(start[0]));
        double curDec = Math.toDegrees(start[1]);
        double targetRa = MountKinematics.norm360(Math.toDegrees(end[0]));
        double targetDec = Math.toDegrees(end[1]);
        double[] velRa = new double[1];
        double[] velDec = new double[1];
        double dt = 0.05;
        double[] prevDir = MountKinematics.axisDirection(curRa, curDec, lat);
        int ticks = 0;
        boolean settled = false;
        while (ticks++ < 4000) {
            double errRa = MountKinematics.wrap180(targetRa - curRa);
            double errDec = targetDec - curDec;
            curRa = MountKinematics.norm360(MountKinematics.stepSlewAxis(curRa, errRa, velRa[0], dt, velRa));
            curDec = MountKinematics.stepSlewAxis(curDec, errDec, velDec[0], dt, velDec);
            double[] dir = MountKinematics.axisDirection(curRa, curDec, lat);
            double dot = prevDir[0] * dir[0] + prevDir[1] * dir[1] + prevDir[2] * dir[2];
            double angle = Math.toDegrees(Math.acos(Astro.clamp(dot, -1.0, 1.0)));
            assertTrue(Double.isFinite(angle) && angle < 12.0, "smooth tube motion per tick, got " + angle);
            prevDir = dir;
            if (Math.abs(MountKinematics.wrap180(targetRa - curRa)) <= MountKinematics.SETTLE_DEG
                    && Math.abs(targetDec - curDec) <= MountKinematics.SETTLE_DEG) {
                settled = true;
                break;
            }
        }
        assertTrue(settled, "GoTo should settle");
        assertTrue(ticks * dt > 10.0, "realistic GoTo takes time, not teleport: " + (ticks * dt));
        assertEquals(targetRa, curRa, 2e-3);
        assertEquals(targetDec, curDec, 2e-3);
    }

    @Test
    void angleWrappingHelpers() {
        assertEquals(180.0, MountKinematics.norm360(180.0), 1e-12);
        assertEquals(10.0, MountKinematics.norm360(-350.0), 1e-12);
        assertEquals(0.0, MountKinematics.norm360(360.0), 1e-12);
        assertEquals(-170.0, MountKinematics.wrap180(190.0), 1e-12);
        assertEquals(170.0, MountKinematics.wrap180(-190.0), 1e-12);
        assertEquals(-179.0, MountKinematics.wrap180(181.0), 1e-12);
        assertEquals(350.0, MountKinematics.norm360(350.0), 1e-12);
    }
}

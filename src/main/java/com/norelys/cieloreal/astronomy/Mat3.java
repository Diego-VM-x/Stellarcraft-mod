package com.norelys.cieloreal.astronomy;

/** Immutable 3x3 matrix, row-major. */
public final class Mat3 {
    public static final Mat3 IDENTITY = new Mat3(1,0,0, 0,1,0, 0,0,1);
    private final double[] m;
    public Mat3(double... values) { if (values.length != 9) throw new IllegalArgumentException(); this.m = values.clone(); }
    public double get(int r, int c) { return m[r*3+c]; }
    public double[] row(int r) { return new double[]{m[r*3], m[r*3+1], m[r*3+2]}; }
    public double[] apply(double[] v) {
        return new double[]{
            m[0]*v[0] + m[1]*v[1] + m[2]*v[2],
            m[3]*v[0] + m[4]*v[1] + m[5]*v[2],
            m[6]*v[0] + m[7]*v[1] + m[8]*v[2]};
    }
    public Mat3 mul(Mat3 o) {
        double[] r = new double[9];
        for (int i=0;i<3;i++) for (int j=0;j<3;j++) {
            double s=0; for (int k=0;k<3;k++) s += m[i*3+k]*o.m[k*3+j];
            r[i*3+j]=s;
        }
        return new Mat3(r);
    }
    public Mat3 transpose() { return new Mat3(m[0],m[3],m[6], m[1],m[4],m[7], m[2],m[5],m[8]); }
    public static Mat3 fromColumns(double[] c0, double[] c1, double[] c2) {
        return new Mat3(c0[0], c1[0], c2[0], c0[1], c1[1], c2[1], c0[2], c1[2], c2[2]);
    }
}

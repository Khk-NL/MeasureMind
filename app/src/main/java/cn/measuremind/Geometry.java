package cn.measuremind;
// Adapted from Pixel Measure. See LICENSE-PixelMeasure.txt (MIT).

/** Pure vector math, no Android types, so it can be unit tested on the JVM. */
public final class Geometry {
    private Geometry() {}

    public static float distance(float[] a, float[] b) {
        float dx = a[0] - b[0], dy = a[1] - b[1], dz = a[2] - b[2];
        return (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /** Sum of consecutive segment lengths; closes the loop when {@code closed}. */
    public static float pathLength(java.util.List<float[]> pts, boolean closed) {
        float total = 0f;
        for (int i = 1; i < pts.size(); i++) total += distance(pts.get(i - 1), pts.get(i));
        if (closed && pts.size() > 2) total += distance(pts.get(pts.size() - 1), pts.get(0));
        return total;
    }

    /**
     * Area of a (near-)planar 3D polygon using Newell's method. Works for any plane
     * orientation (floor, wall, table) and for concave, non-self-intersecting polygons.
     */
    public static float polygonArea(java.util.List<float[]> pts) {
        if (pts == null || pts.size() < 3) return 0f;
        int n = pts.size();
        double nx = 0, ny = 0, nz = 0;
        for (int i = 0; i < n; i++) {
            float[] c = pts.get(i), d = pts.get((i + 1) % n);
            nx += (double) (c[1] - d[1]) * (c[2] + d[2]);
            ny += (double) (c[2] - d[2]) * (c[0] + d[0]);
            nz += (double) (c[0] - d[0]) * (c[1] + d[1]);
        }
        return (float) (0.5 * Math.sqrt(nx * nx + ny * ny + nz * nz));
    }

    public static float[] centroid(java.util.List<float[]> pts) {
        float[] c = new float[3];
        if (pts.isEmpty()) return c;
        for (float[] p : pts) { c[0] += p[0]; c[1] += p[1]; c[2] += p[2]; }
        c[0] /= pts.size(); c[1] /= pts.size(); c[2] /= pts.size();
        return c;
    }

    public static float[] midpoint(float[] a, float[] b) {
        return new float[] {(a[0] + b[0]) / 2f, (a[1] + b[1]) / 2f, (a[2] + b[2]) / 2f};
    }

    /**
     * For height measuring: the point on the vertical line through {@code base}
     * (world +Y is up in ARCore) that is closest to the ray from {@code origin}
     * along {@code dir}. Returns null when the ray is (nearly) vertical.
     */
    public static float[] closestPointOnVertical(float[] base, float[] origin, float[] dir) {
        // Line 1: base + s*(0,1,0). Line 2: origin + t*dir.
        float dx = dir[0], dy = dir[1], dz = dir[2];
        float a = 1f;                               // u.u
        float b = dy;                               // u.v
        float c = dx * dx + dy * dy + dz * dz;      // v.v
        float wx = base[0] - origin[0], wy = base[1] - origin[1], wz = base[2] - origin[2];
        float d = wy;                               // u.w
        float e = dx * wx + dy * wy + dz * wz;      // v.w
        float denom = a * c - b * b;
        if (Math.abs(denom) < 1e-6f) return null;
        float s = (b * e - c * d) / denom;
        return new float[] {base[0], base[1] + s, base[2]};
    }

    /**
     * Intersects a ray ({@code rayOrigin} + t * {@code rayDir}) with a plane defined by
     * {@code planeOrigin} and unit {@code planeNormal}. Returns null if the ray is nearly
     * parallel to the plane or hits outside [{@code minDist}, {@code maxDist}].
     */
    public static float[] rayPlaneIntersect(
            float[] rayOrigin, float[] rayDir,
            float[] planeOrigin, float[] planeNormal,
            float minDist, float maxDist) {
        double denom = rayDir[0] * (double) planeNormal[0]
                + rayDir[1] * (double) planeNormal[1]
                + rayDir[2] * (double) planeNormal[2];
        if (Math.abs(denom) < 0.05) return null;
        double dx = planeOrigin[0] - (double) rayOrigin[0];
        double dy = planeOrigin[1] - (double) rayOrigin[1];
        double dz = planeOrigin[2] - (double) rayOrigin[2];
        double t = (dx * planeNormal[0] + dy * planeNormal[1] + dz * planeNormal[2]) / denom;
        if (!Double.isFinite(t) || t < minDist || t > maxDist) return null;
        return new float[] {
            (float) (rayOrigin[0] + t * rayDir[0]),
            (float) (rayOrigin[1] + t * rayDir[1]),
            (float) (rayOrigin[2] + t * rayDir[2])
        };
    }

    /**
     * Projects a world point with a column-major 4x4 view-projection matrix.
     * Returns {x, y, z, w} in clip space.
     */
    public static float[] toClip(float[] m, float[] p) {
        float x = p[0], y = p[1], z = p[2];
        return new float[] {
            m[0] * x + m[4] * y + m[8] * z + m[12],
            m[1] * x + m[5] * y + m[9] * z + m[13],
            m[2] * x + m[6] * y + m[10] * z + m[14],
            m[3] * x + m[7] * y + m[11] * z + m[15]
        };
    }

    /**
     * Clips a clip-space segment against the plane w = near so points behind the
     * camera never produce wild lines. Returns null when fully behind.
     */
    public static float[][] clipSegment(float[] a, float[] b, float nearW) {
        boolean ain = a[3] >= nearW, bin = b[3] >= nearW;
        if (ain && bin) return new float[][] {a, b};
        if (!ain && !bin) return null;
        float t = (nearW - a[3]) / (b[3] - a[3]);
        float[] q = new float[4];
        for (int i = 0; i < 4; i++) q[i] = a[i] + (b[i] - a[i]) * t;
        return ain ? new float[][] {a, q} : new float[][] {q, b};
    }
    public static double value(String mode, java.util.List<float[]> p) {
        if (p == null || p.size() < 2) return 0;
        float[] a = p.get(0), b = p.get(1);
        if ("area".equals(mode)) return polygonArea(p);
        if ("angle".equals(mode)) {
            if (p.size() < 3) return 0;
            float[] c = p.get(2);
            double bax = a[0] - b[0], bay = a[1] - b[1], baz = a[2] - b[2];
            double bcx = c[0] - b[0], bcy = c[1] - b[1], bcz = c[2] - b[2];
            if (bax * bax + bay * bay + baz * baz == 0 || bcx * bcx + bcy * bcy + bcz * bcz == 0) return 0;
            double dot = bax * bcx + bay * bcy + baz * bcz;
            double cx = bay * bcz - baz * bcy;
            double cy = baz * bcx - bax * bcz;
            double cz = bax * bcy - bay * bcx;
            return Math.toDegrees(Math.atan2(Math.sqrt(cx * cx + cy * cy + cz * cz), dot));
        }
        return "length".equals(mode) ? pathLength(p,false) : distance(a,b);
    }
}

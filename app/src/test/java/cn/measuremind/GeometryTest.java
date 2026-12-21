package cn.measuremind;

import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class GeometryTest {
    private static final float EPS = 1e-4f;

    @Test public void distance_345() {
        assertEquals(5f, Geometry.distance(new float[]{0,0,0}, new float[]{3,4,0}), EPS);
    }

    @Test public void pathLength_openAndClosed() {
        List<float[]> sq = Arrays.asList(new float[]{0,0,0}, new float[]{1,0,0}, new float[]{1,0,1}, new float[]{0,0,1});
        assertEquals(3f, Geometry.pathLength(sq, false), EPS);
        assertEquals(4f, Geometry.pathLength(sq, true), EPS);
    }

    @Test public void area_floorSquare() {
        List<float[]> sq = Arrays.asList(new float[]{0,0,0}, new float[]{2,0,0}, new float[]{2,0,3}, new float[]{0,0,3});
        assertEquals(6f, Geometry.polygonArea(sq), EPS);
    }

    @Test public void area_wallTriangle_anyOrientation() {
        List<float[]> tri = Arrays.asList(new float[]{0,0,0}, new float[]{0,2,0}, new float[]{0,0,2});
        assertEquals(2f, Geometry.polygonArea(tri), EPS);
    }

    @Test public void area_concaveLShape() {
        List<float[]> l = Arrays.asList(new float[]{0,0,0}, new float[]{2,0,0}, new float[]{2,0,1},
                new float[]{1,0,1}, new float[]{1,0,2}, new float[]{0,0,2});
        assertEquals(3f, Geometry.polygonArea(l), EPS);
    }

    @Test public void area_needsThreePoints() {
        assertEquals(0f, Geometry.polygonArea(Arrays.asList(new float[]{0,0,0}, new float[]{1,0,0})), EPS);
    }

    @Test public void vertical_closestPoint() {
        // Camera 2 m away at 1.5 m height, looking level toward the vertical line.
        float[] p = Geometry.closestPointOnVertical(new float[]{0,0,0}, new float[]{0,1.5f,2}, new float[]{0,0,-1});
        assertNotNull(p);
        assertEquals(1.5f, p[1], EPS);
        assertEquals(0f, p[0], EPS);
        // Looking 45 degrees up from 1.5 m, 2 m away -> 3.5 m.
        float[] q = Geometry.closestPointOnVertical(new float[]{0,0,0}, new float[]{0,1.5f,2}, new float[]{0,0.70710677f,-0.70710677f});
        assertEquals(3.5f, q[1], 1e-3f);
    }

    @Test public void vertical_parallelRayIsNull() {
        assertNull(Geometry.closestPointOnVertical(new float[]{0,0,0}, new float[]{1,0,0}, new float[]{0,1,0}));
    }

    @Test public void clip_segmentBehindCamera() {
        float[] a = {0,0,0,1}, b = {0,0,0,-1};
        float[][] c = Geometry.clipSegment(a, b, 0.1f);
        assertNotNull(c);
        assertEquals(0.1f, c[1][3], EPS);
        assertNull(Geometry.clipSegment(new float[]{0,0,0,-1}, new float[]{0,0,0,-2}, 0.1f));
    }

    @Test public void toClip_identity() {
        float[] id = {1,0,0,0, 0,1,0,0, 0,0,1,0, 0,0,0,1};
        assertArrayEquals(new float[]{1,2,3,1}, Geometry.toClip(id, new float[]{1,2,3}), EPS);
    }
    @Test public void spatialAngleAndUndo() {
        List<float[]> p=Arrays.asList(new float[]{1,0,0},new float[]{0,0,0},new float[]{1,0,1});
        assertEquals(45, Geometry.value("angle",p), 0.001);
        assertEquals(1+Math.sqrt(2), Geometry.value("length",p), EPS);
        assertEquals(1, Geometry.value("length",p.subList(0,2)), EPS);
        assertEquals(0, Geometry.value("length",p.subList(0,1)), EPS);
    }
    @Test public void sharedMeasurementModes() {
        List<float[]> p=Arrays.asList(new float[]{3,0,0},new float[]{0,0,0},new float[]{0,4,0});
        assertEquals(7, Geometry.value("length",p), EPS);
        assertEquals(6, Geometry.value("area",p), EPS);
        assertEquals(90, Geometry.value("angle",p), EPS);
        assertEquals(0, Geometry.value("angle",p.subList(0,2)), EPS);
    }

    @Test public void value_nullModeDefaultsToLength() {
        List<float[]> p = Arrays.asList(new float[]{0,0,0}, new float[]{3,4,0});
        assertEquals(5, Geometry.value(null, p), EPS);
        assertEquals(0, Geometry.value("length", null), EPS);
        assertEquals(0, Geometry.polygonArea(null), EPS);
    }

    @Test public void angle_edgeCases() {
        // Straight line (180 degrees)
        List<float[]> straight = Arrays.asList(new float[]{-1,0,0}, new float[]{0,0,0}, new float[]{1,0,0});
        assertEquals(180, Geometry.value("angle", straight), EPS);
        // Zero degrees (same direction)
        List<float[]> zero = Arrays.asList(new float[]{2,0,0}, new float[]{0,0,0}, new float[]{5,0,0});
        assertEquals(0, Geometry.value("angle", zero), EPS);
        // Coincident vertex returns 0, not NaN
        List<float[]> dup = Arrays.asList(new float[]{0,0,0}, new float[]{0,0,0}, new float[]{1,0,0});
        assertEquals(0, Geometry.value("angle", dup), EPS);
    }

    @Test public void rayPlaneIntersect_hitsAndRejects() {
        // Camera at (0, 1, 0) looking down at 45 deg toward horizontal plane y = 0
        float invSqrt2 = (float) (1.0 / Math.sqrt(2.0));
        float[] hit = Geometry.rayPlaneIntersect(
                new float[]{0, 1, 0}, new float[]{0, -invSqrt2, -invSqrt2},
                new float[]{0, 0, 0}, new float[]{0, 1, 0},
                0.12f, 5.0f);
        assertNotNull(hit);
        assertEquals(0f, hit[0], EPS);
        assertEquals(0f, hit[1], EPS);
        assertEquals(-1f, hit[2], EPS);
        // Parallel ray is rejected
        assertNull(Geometry.rayPlaneIntersect(
                new float[]{0, 1, 0}, new float[]{0, 0, -1},
                new float[]{0, 0, 0}, new float[]{0, 1, 0},
                0.12f, 5.0f));
        // Behind camera is rejected
        assertNull(Geometry.rayPlaneIntersect(
                new float[]{0, 1, 0}, new float[]{0, 1, 0},
                new float[]{0, 0, 0}, new float[]{0, 1, 0},
                0.12f, 5.0f));
        // Beyond maxDist is rejected
        assertNull(Geometry.rayPlaneIntersect(
                new float[]{0, 10, 0}, new float[]{0, -1, 0},
                new float[]{0, 0, 0}, new float[]{0, 1, 0},
                0.12f, 5.0f));
    }
}

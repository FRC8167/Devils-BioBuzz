package org.firstinspires.ftc.teamcode.Cogintilities;

import com.pedropathing.math.Pose;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

public final class CoupledPoseFilter {

    public static final int DEFAULT_MIN_FRAMES = 4;
    public static final double DEFAULT_TRIM_RATIO = 0.25;
    public static final double DEFAULT_RAD_TO_INCH_WEIGHT = 24.0;

    private CoupledPoseFilter() {
        // Prevent instantiation
    }

    // Per-thread reusable scratchpads for zero-GC calls and thread safety
    private static final class Scratchpad {
        double[] xs = new double[16];
        double[] ys = new double[16];
        double[] sins = new double[16];
        double[] coss = new double[16];
        double[] scores = new double[16];
        double[] scratch = new double[16];

        void ensureCapacity(int required) {
            if (xs.length >= required) return;
            int newCap = Math.max(required, xs.length * 2);
            xs = new double[newCap];
            ys = new double[newCap];
            sins = new double[newCap];
            coss = new double[newCap];
            scores = new double[newCap];
            scratch = new double[newCap];
        }
    }

    private static final ThreadLocal<Scratchpad> BUFFERS =
            ThreadLocal.withInitial(Scratchpad::new);

    /**
     * Filters AprilTag poses using default tuning constants
     * (minFrames = 4, trimRatio = 0.25, radToInchWeight = 24.0).
     *
     * @param poses List of tag-derived poses (heading in radians).
     * @return      The filtered Pose, or null if fewer than 4 valid frames are provided.
     */
    public static Pose getCoupledTrimmedPose(List<Pose> poses) {
        return getCoupledTrimmedPose(
                poses, DEFAULT_MIN_FRAMES, DEFAULT_TRIM_RATIO, DEFAULT_RAD_TO_INCH_WEIGHT);
    }

    /**
     * Filters AprilTag poses by rejecting entire outlier frames based on combined
     * translational and rotational error.
     *
     * @param poses           List of tag-derived poses (heading in radians).
     * @param minFrames       Minimum valid frames required; returns null if fewer (e.g., 4 or 5).
     * @param trimRatio       Fraction of worst frames to drop (e.g., 0.20 to 0.25).
     * @param radToInchWeight Weight converting 1 radian of error into equivalent inches
     *                        (18.0 to 30.0 balances typical AprilTag noise; 24.0 is a solid default).
     * @return                The filtered Pose, or null if fewer than minFrames valid frames are provided.
     */
    public static Pose getCoupledTrimmedPose(
            List<Pose> poses, int minFrames, double trimRatio, double radToInchWeight) {

        if (poses == null || minFrames <= 0) return null;

        int rawSize = poses.size();
        if (rawSize < minFrames) return null;

        Scratchpad buf = Objects.requireNonNull(BUFFERS.get());
        buf.ensureCapacity(rawSize);

        double[] xs = buf.xs;
        double[] ys = buf.ys;
        double[] sins = buf.sins;
        double[] coss = buf.coss;
        double[] scores = buf.scores;
        double[] scratch = buf.scratch;

        // 1. Single pass: filter nulls, extract coordinates, and cache sin/cos
        int n = 0;
        double sinSum = 0.0;
        double cosSum = 0.0;

        for (int i = 0; i < rawSize; i++) {
            Pose p = poses.get(i);
            if (p == null) continue;

            double h = p.heading();
            double s = Math.sin(h);
            double c = Math.cos(h);

            xs[n] = p.x();
            ys[n] = p.y();
            sins[n] = s;
            coss[n] = c;

            sinSum += s;
            cosSum += c;
            n++;
        }

        if (n < minFrames) return null;

        int keepCount = Math.max(1, (int) Math.round(n * (1.0 - trimRatio)));
        if (keepCount > n) keepCount = n;

        // 2. Component-wise median via reusable scratch buffer
        System.arraycopy(xs, 0, scratch, 0, n);
        Arrays.sort(scratch, 0, n);
        double medX = (n & 1) == 1 ? scratch[n >> 1] : 0.5 * (scratch[(n >> 1) - 1] + scratch[n >> 1]);

        System.arraycopy(ys, 0, scratch, 0, n);
        Arrays.sort(scratch, 0, n);
        double medY = (n & 1) == 1 ? scratch[n >> 1] : 0.5 * (scratch[(n >> 1) - 1] + scratch[n >> 1]);

        double meanHeading0 = Math.atan2(sinSum, cosSum);
        double meanSin = Math.sin(meanHeading0);
        double meanCos = Math.cos(meanHeading0);

        // 3. Combined translational + rotational error score per frame
        for (int i = 0; i < n; i++) {
            double dx = xs[i] - medX;
            double dy = ys[i] - medY;
            double posErr = Math.sqrt(dx * dx + dy * dy);

            double sinDiff = sins[i] * meanCos - coss[i] * meanSin;
            double cosDiff = coss[i] * meanCos + sins[i] * meanSin;
            double rotErr = Math.abs(Math.atan2(sinDiff, cosDiff));

            scores[i] = posErr + (rotErr * radToInchWeight);
        }

        // 4. Find cutoff threshold
        System.arraycopy(scores, 0, scratch, 0, n);
        Arrays.sort(scratch, 0, n);
        double maxScore = scratch[keepCount - 1];

        // 5. Average surviving frames
        double sumX = 0.0, sumY = 0.0, trimSin = 0.0, trimCos = 0.0;
        int kept = 0;

        for (int i = 0; i < n; i++) {
            if (scores[i] <= maxScore && kept < keepCount) {
                sumX += xs[i];
                sumY += ys[i];
                trimSin += sins[i];
                trimCos += coss[i];
                kept++;
            }
        }

        double invKept = 1.0 / kept;
        return new Pose(sumX * invKept, sumY * invKept, Math.atan2(trimSin, trimCos));
    }
}

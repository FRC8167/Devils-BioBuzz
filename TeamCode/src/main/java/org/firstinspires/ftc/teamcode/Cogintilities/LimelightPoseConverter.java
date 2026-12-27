package org.firstinspires.ftc.teamcode.Cogintilities;

import org.firstinspires.ftc.robotcore.external.navigation.AngleUnit;
import org.firstinspires.ftc.robotcore.external.navigation.DistanceUnit;
import org.firstinspires.ftc.robotcore.external.navigation.Pose3D;
import org.firstinspires.ftc.robotcore.external.navigation.Position;
import org.firstinspires.ftc.robotcore.external.navigation.YawPitchRollAngles;
import java.util.Objects;

/**
 * Converts a Limelight 3A Camera-Space Pose3D (from FiducialResult.getTargetPoseCameraSpace())
 * into FTC Robot Space (+X Forward, +Y Left, +Z Up, in meters and degrees).
 */
public final class LimelightPoseConverter {

    // Exact mounting values converted from Limelight t6c_rs:
    // [0.14413 (Forward), -0.053 (Right), 0.26963 (Up), 90 (Roll), 45 (Pitch), 0 (Yaw)]
    private static final double FORWARD_METERS = 0.14413; // +X Forward
    private static final double LEFT_METERS    = 0.12500; // +Y Left (negated from Limelight's -0.053 Right) adjusted with cad
    private static final double UP_METERS      = 0.26963; // +Z Up from floor

    private static final double ROLL_DEG       = 90.0;    // 90 deg vertical roll
    private static final double PITCH_DEG      = -45.0;   // -45 deg in right-hand rule = 45 deg tilted UP
    private static final double YAW_DEG        = 0.0;     // 0 deg facing straight forward

    // Precomputed R_mount scalar constants for ultra-fast position transforms
    private static final double M00, M01, M02;
    private static final double M10, M11, M12;
    private static final double M20, M21, M22;

    // Precomputed matrices for full Pose3D orientation transforms
    private static final Mat3 C_TRANSPOSE = new Mat3();
    private static final Mat3 R_MOUNT_TIMES_C = new Mat3();

    // Thread-safe reusable scratch matrices so full Pose3D allocates zero arrays
    private static final ThreadLocal<Scratch> SCRATCH = ThreadLocal.withInitial(Scratch::new);

    static {
        Mat3 rMount = new Mat3();
        rMount.setFromEulerDegrees(ROLL_DEG, PITCH_DEG, YAW_DEG);

        M00 = rMount.m00; M01 = rMount.m01; M02 = rMount.m02;
        M10 = rMount.m10; M11 = rMount.m11; M12 = rMount.m12;
        M20 = rMount.m20; M21 = rMount.m21; M22 = rMount.m22;

        // Camera-to-robot coordinate basis change matrix C:
        // C maps Camera Space (+X Right, +Y Down, +Z Forward) to Robot Space (+X Forward, +Y Left, +Z Up)
        Mat3 cMatrix = new Mat3();
        cMatrix.set(
                0,  0,  1,
                -1,  0,  0,
                0, -1,  0
        );

        cMatrix.invertRotation(C_TRANSPOSE);
        rMount.multiply(cMatrix, R_MOUNT_TIMES_C);
    }

    private LimelightPoseConverter() {
        // Static utility class
    }

    /**
     * FAST PATH: Converts a Camera-Space target Pose3D into FTC Robot-Space Position (+X Forward, +Y Left, +Z Up).
     * Skips all orientation math and uses zero matrix operations.
     *
     * @param targetPoseCameraSpace Pose3D from fiducialResult.getTargetPoseCameraSpace()
     * @return Target Position relative to the robot's center on the floor (in meters)
     */
    public static Position toRobotPosition(Pose3D targetPoseCameraSpace) {
        if (targetPoseCameraSpace == null) {
//            return new Position(DistanceUnit.METER, 0, 0, 0, 0);
            return null;
        }

        // 1. Extract target position in Camera Space (in meters)
        Position camPos = targetPoseCameraSpace.getPosition().toUnit(DistanceUnit.METER);

        // 2. Map Limelight Camera Space (+X Right, +Y Down, +Z Forward)
        //    to unrotated Robot Space (+X Forward, +Y Left, +Z Up)
        double x = camPos.z;   // Camera +Z (out of lens) -> Robot +X (forward)
        double y = -camPos.x;  // Camera +X (right)       -> Robot -Y (right)
        double z = -camPos.y;  // Camera +Y (down)        -> Robot -Z (down)

        // 3. Rotate position vector by precomputed R_mount and add camera physical translation offset
        double robotX = (M00 * x + M01 * y + M02 * z) + FORWARD_METERS;
        double robotY = (M10 * x + M11 * y + M12 * z) + LEFT_METERS;
        double robotZ = (M20 * x + M21 * y + M22 * z) + UP_METERS;

        return new Position(DistanceUnit.METER, robotX, robotY, robotZ, camPos.acquisitionTime);
    }

    /**
     * FULL POSE PATH: Converts a Camera-Space target Pose3D into FTC Robot Space (+X Forward, +Y Left, +Z Up).
     *
     * @param targetPoseCameraSpace Pose3D from fiducialResult.getTargetPoseCameraSpace()
     * @return Target Pose3D relative to the robot's center on the floor (in meters and degrees)
     */
    public static Pose3D toRobotSpace(Pose3D targetPoseCameraSpace) {
        if (targetPoseCameraSpace == null) {
//            return new Pose3D(
//                    new Position(DistanceUnit.METER, 0, 0, 0, 0),
//                    new YawPitchRollAngles(AngleUnit.DEGREES, 0, 0, 0, 0)
//            );
            return null;
        }

        Position robotPos = toRobotPosition(targetPoseCameraSpace);
        YawPitchRollAngles camRot = targetPoseCameraSpace.getOrientation();

        Scratch s = Objects.requireNonNull(SCRATCH.get());
        s.rTargetCam.setFromEulerDegrees(
                camRot.getRoll(AngleUnit.DEGREES),
                camRot.getPitch(AngleUnit.DEGREES),
                camRot.getYaw(AngleUnit.DEGREES)
        );

        // R_combined = (R_mount * C) * R_targetCam * C^T
        R_MOUNT_TIMES_C.multiply(s.rTargetCam, s.tempMat);
        s.tempMat.multiply(C_TRANSPOSE, s.rCombined);

        return new Pose3D(
                robotPos,
                s.rCombined.toYawPitchRollAngles(camRot.getAcquisitionTime())
        );
    }

    private static final class Scratch {
        final Mat3 rTargetCam = new Mat3();
        final Mat3 tempMat = new Mat3();
        final Mat3 rCombined = new Mat3();
    }

    @SuppressWarnings({"SameParameterValue", "unused"})
    private static final class Mat3 {
        double m00, m01, m02;
        double m10, m11, m12;
        double m20, m21, m22;

        void set(double m00, double m01, double m02,
                 double m10, double m11, double m12,
                 double m20, double m21, double m22) {
            this.m00 = m00; this.m01 = m01; this.m02 = m02;
            this.m10 = m10; this.m11 = m11; this.m12 = m12;
            this.m20 = m20; this.m21 = m21; this.m22 = m22;
        }

        void setFromEulerDegrees(double rollDeg, double pitchDeg, double yawDeg) {
            double r = Math.toRadians(rollDeg);
            double p = Math.toRadians(pitchDeg);
            double y = Math.toRadians(yawDeg);

            double cr = Math.cos(r), sr = Math.sin(r);
            double cp = Math.cos(p), sp = Math.sin(p);
            double cy = Math.cos(y), sy = Math.sin(y);

            // ZYX intrinsic rotation matrix (Yaw * Pitch * Roll)
            m00 = cy * cp;
            m01 = cy * sp * sr - sy * cr;
            m02 = cy * sp * cr + sy * sr;

            m10 = sy * cp;
            m11 = sy * sp * sr + cy * cr;
            m12 = sy * sp * cr - cy * sr;

            m20 = -sp;
            m21 = cp * sr;
            m22 = cp * cr;
        }

        void multiply(Mat3 other, Mat3 out) {
            double r00 = m00 * other.m00 + m01 * other.m10 + m02 * other.m20;
            double r01 = m00 * other.m01 + m01 * other.m11 + m02 * other.m21;
            double r02 = m00 * other.m02 + m01 * other.m12 + m02 * other.m22;

            double r10 = m10 * other.m00 + m11 * other.m10 + m12 * other.m20;
            double r11 = m10 * other.m01 + m11 * other.m11 + m12 * other.m21;
            double r12 = m10 * other.m02 + m11 * other.m12 + m12 * other.m22;

            double r20 = m20 * other.m00 + m21 * other.m10 + m22 * other.m20;
            double r21 = m20 * other.m01 + m21 * other.m11 + m22 * other.m21;
            double r22 = m20 * other.m02 + m21 * other.m12 + m22 * other.m22;

            out.m00 = r00; out.m01 = r01; out.m02 = r02;
            out.m10 = r10; out.m11 = r11; out.m12 = r12;
            out.m20 = r20; out.m21 = r21; out.m22 = r22;
        }

        void invertRotation(Mat3 out) {
            double t01 = m10, t02 = m20;
            double t10 = m01, t12 = m21;
            double t20 = m02, t21 = m12;

            out.m00 = m00; out.m01 = t01; out.m02 = t02;
            out.m10 = t10; out.m11 = m11; out.m12 = t12;
            out.m20 = t20; out.m21 = t21; out.m22 = m22;
        }

        YawPitchRollAngles toYawPitchRollAngles(long acquisitionTime) {
            double pitch = Math.asin(-Math.max(-1.0, Math.min(1.0, m20)));
            double yaw;
            double roll;

            if (Math.abs(Math.cos(pitch)) > 1e-6) {
                yaw = Math.atan2(m10, m00);
                roll = Math.atan2(m21, m22);
            } else {
                yaw = Math.atan2(-m01, m11);
                roll = 0.0;
            }

            return new YawPitchRollAngles(
                    AngleUnit.DEGREES,
                    Math.toDegrees(yaw),
                    Math.toDegrees(pitch),
                    Math.toDegrees(roll),
                    acquisitionTime
            );
        }
    }
}

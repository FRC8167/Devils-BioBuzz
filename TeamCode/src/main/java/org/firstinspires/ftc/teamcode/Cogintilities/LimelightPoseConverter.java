package org.firstinspires.ftc.teamcode.Cogintilities;

import org.firstinspires.ftc.robotcore.external.navigation.AngleUnit;
import org.firstinspires.ftc.robotcore.external.navigation.DistanceUnit;
import org.firstinspires.ftc.robotcore.external.navigation.Pose3D;
import org.firstinspires.ftc.robotcore.external.navigation.Position;
import org.firstinspires.ftc.robotcore.external.navigation.YawPitchRollAngles;

/**
 * Converts a Limelight 3A Camera-Space Pose3D (from FiducialResult.getTargetPoseCameraSpace())
 * into FTC Robot Space (+X Forward, +Y Left, +Z Up, in meters and degrees).
 */
public final class LimelightPoseConverter {

    // Exact mounting values converted from Limelight t6c_rs:
    // [0.14413 (Forward), -0.053 (Right), 0.26963 (Up), 90 (Roll), 45 (Pitch), 0 (Yaw)]
    private static final double FORWARD_METERS = 0.14413; // +X Forward
    private static final double LEFT_METERS    = 0.12500;   // +Y Left (negated from Limelight's -0.053 Right) adjusted with cad
    private static final double UP_METERS      = 0.26963; // +Z Up from floor

    private static final double ROLL_DEG       = 90.0;    // 90 deg vertical roll
    private static final double PITCH_DEG      = -45.0;   // -45 deg in right-hand rule = 45 deg tilted UP
    private static final double YAW_DEG        = 0.0;     // 0 deg facing straight forward

    private LimelightPoseConverter() {
        // Static utility class
    }

    /**
     * Converts a Camera-Space target Pose3D into FTC Robot Space (+X Forward, +Y Left, +Z Up).
     *
     * @param targetPoseCameraSpace Pose3D from fiducialResult.getTargetPoseCameraSpace()
     * @return Target Pose3D relative to the robot's center on the floor (in meters and degrees)
     */
    public static Pose3D toRobotSpace(Pose3D targetPoseCameraSpace) {
        if (targetPoseCameraSpace == null) {
            return new Pose3D(
                    new Position(DistanceUnit.METER, 0, 0, 0, 0),
                    new YawPitchRollAngles(AngleUnit.DEGREES, 0, 0, 0, 0)
            );
        }

        // 1. Extract target position in Camera Space (in meters)
        Position camPos = targetPoseCameraSpace.getPosition().toUnit(DistanceUnit.METER);
        YawPitchRollAngles camRot = targetPoseCameraSpace.getOrientation();

        // 2. Map Limelight Camera Space (+X Right, +Y Down, +Z Forward)
        //    to unrotated Robot Space (+X Forward, +Y Left, +Z Up)
        double x = camPos.z;   // Camera +Z (out of lens) -> Robot +X (forward)
        double y = -camPos.x;  // Camera +X (right)       -> Robot -Y (right)
        double z = -camPos.y;  // Camera +Y (down)        -> Robot -Z (down)

        // 3. Apply camera mounting rotations in reverse kinematic order: Roll -> Pitch -> Yaw
        // Step A: Roll around X-axis (90 deg)
        double rRad = Math.toRadians(ROLL_DEG);
        double y1 = y * Math.cos(rRad) - z * Math.sin(rRad);
        double z1 = y * Math.sin(rRad) + z * Math.cos(rRad);
        double x1 = x;

        // Step B: Pitch around Y-axis (-45 deg = tilted up)
        double pRad = Math.toRadians(PITCH_DEG);
        double x2 = x1 * Math.cos(pRad) + z1 * Math.sin(pRad);
        double z2 = -x1 * Math.sin(pRad) + z1 * Math.cos(pRad);
        double y2 = y1;

        // Step C: Yaw around Z-axis (0 deg)
        double yRad = Math.toRadians(YAW_DEG);
        double x3 = x2 * Math.cos(yRad) - y2 * Math.sin(yRad);
        double y3 = x2 * Math.sin(yRad) + y2 * Math.cos(yRad);
        double z3 = z2;

        // 4. Add camera physical translation offset on the robot
        double robotX = x3 + FORWARD_METERS;
        double robotY = y3 + LEFT_METERS;
        double robotZ = z3 + UP_METERS;

        // 5. Transform target orientation into Robot Space via 3x3 rotation matrix multiplication
        double[][] rMount = buildRotationMatrix(ROLL_DEG, PITCH_DEG, YAW_DEG);
        // Convert Limelight camera-frame Euler angles into right-handed camera frame before multiplying
        double[][] rTarget = buildRotationMatrix(
                camRot.getYaw(AngleUnit.DEGREES),
                -camRot.getRoll(AngleUnit.DEGREES),
                -camRot.getPitch(AngleUnit.DEGREES)
        );
        double[][] rCombined = multiply3x3(rMount, rTarget);
        double[] robotYPR = extractYawPitchRollDegrees(rCombined);

        return new Pose3D(
                new Position(DistanceUnit.METER, robotX, robotY, robotZ, camPos.acquisitionTime),
                new YawPitchRollAngles(
                        AngleUnit.DEGREES,
                        robotYPR[0], // Yaw
                        robotYPR[1], // Pitch
                        robotYPR[2], // Roll
                        camRot.getAcquisitionTime()
                )
        );
    }

    private static double[][] buildRotationMatrix(double rollDeg, double pitchDeg, double yawDeg) {
        double r = Math.toRadians(rollDeg);
        double p = Math.toRadians(pitchDeg);
        double y = Math.toRadians(yawDeg);

        double cr = Math.cos(r), sr = Math.sin(r);
        double cp = Math.cos(p), sp = Math.sin(p);
        double cy = Math.cos(y), sy = Math.sin(y);

        // ZYX intrinsic rotation matrix (Yaw * Pitch * Roll)
        return new double[][] {
                { cy * cp, cy * sp * sr - sy * cr, cy * sp * cr + sy * sr },
                { sy * cp, sy * sp * sr + cy * cr, sy * sp * cr - cy * sr },
                { -sp,     cp * sr,                cp * cr }
        };
    }

    private static double[][] multiply3x3(double[][] a, double[][] b) {
        double[][] res = new double[3][3];
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                res[i][j] = a[i][0] * b[0][j] + a[i][1] * b[1][j] + a[i][2] * b[2][j];
            }
        }
        return res;
    }

    private static double[] extractYawPitchRollDegrees(double[][] m) {
        double pitch = Math.asin(-Math.max(-1.0, Math.min(1.0, m[2][0])));
        double yaw;
        double roll;

        if (Math.abs(Math.cos(pitch)) > 1e-6) {
            yaw = Math.atan2(m[1][0], m[0][0]);
            roll = Math.atan2(m[2][1], m[2][2]);
        } else {
            yaw = Math.atan2(-m[0][1], m[1][1]);
            roll = 0.0;
        }

        return new double[] {
                Math.toDegrees(yaw),
                Math.toDegrees(pitch),
                Math.toDegrees(roll)
        };
    }
}

package org.firstinspires.ftc.teamcode.SubSystems;

import com.pedropathing.follower.Follower;
import com.pedropathing.math.Pose;
import com.qualcomm.hardware.limelightvision.LLResult;
import com.qualcomm.hardware.limelightvision.LLResultTypes;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.firstinspires.ftc.teamcode.SubSystems.FieldState.HiveColor;
import static org.firstinspires.ftc.teamcode.SubSystems.FieldState.HiveState;

import org.firstinspires.ftc.robotcore.external.navigation.Pose3D;
import org.firstinspires.ftc.robotcore.external.navigation.Position;
import org.firstinspires.ftc.teamcode.Cogintilities.LimelightPoseConverter;

/**
 * IMU-independent 3D Vision Tracking Processor designed for FTC BIOBUZZ.
 * Calculates absolute field pose, tracks Hive States, updates FieldState singleton,
 * and updates a Pedro Pathing Follower using a bottom-left origin coordinate frame.
 */
public class HiveVisionProcessor {

    public static class HiveConfig {
        public final HiveColor color;
        public final boolean isOppositeFace;
        public final double offsetAlongShaft;
        public final double shaftXFieldCoord;

        public HiveConfig(HiveColor color, boolean isOppositeFace, double offsetAlongShaft, double shaftXFieldCoord) {
            this.color = color;
            this.isOppositeFace = isOppositeFace;
            this.offsetAlongShaft = offsetAlongShaft;
            this.shaftXFieldCoord = shaftXFieldCoord;
        }
    }

    /**
     * Cache container for a single tag observation to prevent redundant 3D pose transformations.
     */
    private static class TagObservation {
        public final LLResultTypes.FiducialResult rawResult;
        public final HiveConfig config;
        public final Position robotPosition;

        public TagObservation(LLResultTypes.FiducialResult rawResult, HiveConfig config, Position robotPosition) { //Converted to position to optimize
            this.rawResult = rawResult;
            this.config = config;
            this.robotPosition = robotPosition;
        }
    }

    private static final double METERS_TO_INCHES = 39.37007874015748;
    private static final double HIVE_SPACING_X = 25.5; // Center-to-center distance between Red and Blue shafts
    private static final double RED_SHAFT_FIELD_X = -(HIVE_SPACING_X / 2.0); // -12.75 in
    private static final double BLUE_SHAFT_FIELD_X = (HIVE_SPACING_X / 2.0);  // +12.75 in
    private static final double TOWER_FIELD_Y = 0.00;
    private static final double TOWER_SHAFT_FIELD_ANGLE_RAD = 0.0; //Math.PI / 2.0;  // Shafts run parallel to Y-Axis, but tags parallel to X-Axis (So 0 is correct)

    private static final double HORIZONTAL_DISTANCE = 42.91 / 2.0 - 9.938 + 2.75; // ~14.267 in
    private static final double PIVOT_HEIGHT        = 43.95;
    private static final double VERTICAL_DROP       = PIVOT_HEIGHT - 42.451532;     // ~1.498 in

    private static final double HIVE_PIVOT_OFFSET_ANGLE_DEG = Math.toDegrees(Math.atan2(VERTICAL_DROP, HORIZONTAL_DISTANCE)); // ~5.9958 deg

    private static final double TARGET_STATE_MAGNITUDE = 30.0;
    private static final double STATE_TOLERANCE = 8.0; //TODO: Tweak

    private final Map<Integer, HiveConfig> tagMap = new HashMap<>();

    // --- Stored Fields for External Access ---
    private double latestVisionX = 0.0;
    private double latestVisionY = 0.0;
    private double latestVisionHeadingRad = 0.0;
    private boolean hasValidPose = false;

    public HiveVisionProcessor() {
        // --- RED HIVE CONFIGURATION (IDs 30-37) ---
        tagMap.put(30, new HiveConfig(HiveColor.RED, false,  6.5, RED_SHAFT_FIELD_X));
        tagMap.put(31, new HiveConfig(HiveColor.RED, false,   2.75, RED_SHAFT_FIELD_X));
        tagMap.put(32, new HiveConfig(HiveColor.RED, false,  -2.75, RED_SHAFT_FIELD_X));
        tagMap.put(33, new HiveConfig(HiveColor.RED, false, -6.5, RED_SHAFT_FIELD_X));
        tagMap.put(34, new HiveConfig(HiveColor.RED, true,  -6.5, RED_SHAFT_FIELD_X));
        tagMap.put(35, new HiveConfig(HiveColor.RED, true,   -2.75, RED_SHAFT_FIELD_X));
        tagMap.put(36, new HiveConfig(HiveColor.RED, true,    2.75, RED_SHAFT_FIELD_X));
        tagMap.put(37, new HiveConfig(HiveColor.RED, true,   6.5, RED_SHAFT_FIELD_X));

        // --- BLUE HIVE CONFIGURATION (IDs 38-45) ---
        tagMap.put(38, new HiveConfig(HiveColor.BLUE, true, -6.5, BLUE_SHAFT_FIELD_X));
        tagMap.put(39, new HiveConfig(HiveColor.BLUE, true,  -2.75, BLUE_SHAFT_FIELD_X));
        tagMap.put(40, new HiveConfig(HiveColor.BLUE, true,   2.75, BLUE_SHAFT_FIELD_X));
        tagMap.put(41, new HiveConfig(HiveColor.BLUE, true,  6.5, BLUE_SHAFT_FIELD_X));
        tagMap.put(42, new HiveConfig(HiveColor.BLUE, false, 6.5, BLUE_SHAFT_FIELD_X));
        tagMap.put(43, new HiveConfig(HiveColor.BLUE, false,  2.75, BLUE_SHAFT_FIELD_X));
        tagMap.put(44, new HiveConfig(HiveColor.BLUE, false, -2.75, BLUE_SHAFT_FIELD_X));
        tagMap.put(45, new HiveConfig(HiveColor.BLUE, false, -6.5, BLUE_SHAFT_FIELD_X));
    }

    /**
     * Call continuously in your loop to parse Limelight frames and refresh stored states and poses.
     */
    public void updateGlobalTracking(LLResult result) {
        if (result == null || !result.isValid() || result.getFiducialResults() == null) {
            hasValidPose = false;
            return;
        }

        List<TagObservation> redNorthVisibleTags = new ArrayList<>();
        List<TagObservation> redSouthVisibleTags = new ArrayList<>();
        List<TagObservation> blueNorthVisibleTags = new ArrayList<>();
        List<TagObservation> blueSouthVisibleTags = new ArrayList<>();

        List<LLResultTypes.FiducialResult> fiducialResults = result.getFiducialResults();

        // Single-pass transformation: convert each camera-space pose to robot space ONCE
        for (LLResultTypes.FiducialResult f : fiducialResults) {
            HiveConfig cfg = tagMap.get(f.getFiducialId());
            Pose3D targetInCameraSpace = f.getTargetPoseCameraSpace();
            if (cfg == null || targetInCameraSpace == null) continue;

            Position robotPosition = LimelightPoseConverter.toRobotPosition(targetInCameraSpace);
            TagObservation obs = new TagObservation(f, cfg, robotPosition);

            if (cfg.color == HiveColor.RED) {
                if (cfg.isOppositeFace)
                    redNorthVisibleTags.add(obs);
                else redSouthVisibleTags.add(obs);
            } else {
                if (cfg.isOppositeFace)
                    blueSouthVisibleTags.add(obs);
                else blueNorthVisibleTags.add(obs);
            }
        }

        // --- Calculate Angles (averaging height Z across visible tags per face) ---
        List<Double> redAngles = new ArrayList<>();
        if (!redNorthVisibleTags.isEmpty()) {
            redNorthVisibleTags.stream()
                    .mapToDouble(obs -> obs.robotPosition.z)
                    .average()
                    .ifPresent(avgZ -> redAngles.add(-calculateHiveAngle(avgZ)));
        }
        if (!redSouthVisibleTags.isEmpty()) {
            redSouthVisibleTags.stream()
                    .mapToDouble(obs -> obs.robotPosition.z)
                    .average()
                    .ifPresent(avgZ -> redAngles.add(calculateHiveAngle(avgZ)));
        }
        double redAvgAngle = redAngles.isEmpty() ? Double.NaN : redAngles.stream().mapToDouble(a -> a).average().orElse(Double.NaN);

        List<Double> blueAngles = new ArrayList<>();
        if (!blueNorthVisibleTags.isEmpty()) {
            blueNorthVisibleTags.stream()
                    .mapToDouble(obs -> obs.robotPosition.z)
                    .average()
                    .ifPresent(avgZ -> blueAngles.add(calculateHiveAngle(avgZ)));
        }
        if (!blueSouthVisibleTags.isEmpty()) {
            blueSouthVisibleTags.stream()
                    .mapToDouble(obs -> obs.robotPosition.z)
                    .average()
                    .ifPresent(avgZ -> blueAngles.add(-calculateHiveAngle(avgZ)));
        }
        double blueAvgAngle = blueAngles.isEmpty() ? Double.NaN : blueAngles.stream().mapToDouble(a -> a).average().orElse(Double.NaN);

        // --- Calculate Poses (requires >= 2 tags) using cached robot poses ---
        List<Pose> redPoses = new ArrayList<>();
        if (redNorthVisibleTags.size() >= 2 && !Double.isNaN(redAvgAngle)) {
            Pose p = calculatePoseFromShaft(redNorthVisibleTags, redAvgAngle, RED_SHAFT_FIELD_X);
            if (p != null) redPoses.add(p);
        }
        if (redSouthVisibleTags.size() >= 2 && !Double.isNaN(redAvgAngle)) {
            Pose p = calculatePoseFromShaft(redSouthVisibleTags, redAvgAngle, RED_SHAFT_FIELD_X);
            if (p != null) redPoses.add(p);
        }

        List<Pose> bluePoses = new ArrayList<>();
        if (blueNorthVisibleTags.size() >= 2 && !Double.isNaN(blueAvgAngle)) {
            Pose p = calculatePoseFromShaft(blueNorthVisibleTags, blueAvgAngle, BLUE_SHAFT_FIELD_X);
            if (p != null) bluePoses.add(p);
        }
        if (blueSouthVisibleTags.size() >= 2 && !Double.isNaN(blueAvgAngle)) {
            Pose p = calculatePoseFromShaft(blueSouthVisibleTags, blueAvgAngle, BLUE_SHAFT_FIELD_X);
            if (p != null) bluePoses.add(p);
        }

        List<Pose> allPoses = new ArrayList<>();
        allPoses.addAll(redPoses);
        allPoses.addAll(bluePoses);

        if (!allPoses.isEmpty()) {
            double avgX = allPoses.stream().mapToDouble(Pose::x).average().orElse(Double.NaN);
            double avgY = allPoses.stream().mapToDouble(Pose::y).average().orElse(Double.NaN);

            double sumSin = allPoses.stream().mapToDouble(p -> Math.sin(p.heading())).sum();
            double sumCos = allPoses.stream().mapToDouble(p -> Math.cos(p.heading())).sum();
            double avgHeading = Math.atan2(sumSin, sumCos);

            if (Double.isNaN(avgX) || Double.isNaN(avgY) || Double.isNaN(avgHeading)) {
                hasValidPose = false;
            } else {
                latestVisionX = avgX;
                latestVisionY = avgY;
                latestVisionHeadingRad = avgHeading;
                hasValidPose = true;
            }
        } else {
            hasValidPose = false;
        }

        FieldState.getInstance().blueAproxAngle = blueAvgAngle;
        FieldState.getInstance().redAproxAngle = redAvgAngle;

        if (!Double.isNaN(redAvgAngle)) updateRedState(resolveHiveStateRed(redAvgAngle));
        if (!Double.isNaN(blueAvgAngle)) updateBlueState(resolveHiveStateBlue(blueAvgAngle));
    }

    private double calculateHiveAngle(double zHeightM) {
        double heightAbovePivot = zHeightM * METERS_TO_INCHES - PIVOT_HEIGHT;
        double tagAngle = Math.toDegrees(Math.asin(heightAbovePivot / HORIZONTAL_DISTANCE));
        return tagAngle + HIVE_PIVOT_OFFSET_ANGLE_DEG; // Hive Angle
    }

    private void updateRedState(HiveState newState) {
        HiveState currentState = FieldState.getInstance().getRedHiveState();
        if (currentState != newState) {
            if ((currentState == HiveState.STARTING && newState == HiveState.REVERSED_TIPPED) ||
                (currentState == HiveState.REVERSED_TIPPED && newState == HiveState.STARTING)) {
                FieldState.getInstance().incrementEstimatedRedTips();
            }
            FieldState.getInstance().setRedHiveState(newState);
        }
    }

    private void updateBlueState(HiveState newState) {
        HiveState currentState = FieldState.getInstance().getBlueHiveState();
        if (currentState != newState) {
            if ((currentState == HiveState.STARTING && newState == HiveState.REVERSED_TIPPED) ||
                (currentState == HiveState.REVERSED_TIPPED && newState == HiveState.STARTING)) {
                FieldState.getInstance().incrementEstimatedBlueTips();
            }
            FieldState.getInstance().setBlueHiveState(newState);
        }
    }

    @SuppressWarnings("UnnecessaryLocalVariable")
    private Pose calculatePoseFromShaft(List<TagObservation> visibleTags, double activeHiveAngleDeg, double activeFieldShaftX) {
        if (visibleTags.size() < 2 || Double.isNaN(activeHiveAngleDeg)) return null;

        // Universal snap-to-resting-position check (regardless of color)
        double magnitudeCorrectedAngle = evaluateSignedAngle(activeHiveAngleDeg);
        if (Double.isNaN(magnitudeCorrectedAngle)) return null;

        visibleTags.sort(Comparator.comparingDouble(obs -> obs.config.offsetAlongShaft));

        TagObservation first = visibleTags.get(0);
        TagObservation last  = visibleTags.get(visibleTags.size() - 1);

        double spanAlongShaft = last.config.offsetAlongShaft - first.config.offsetAlongShaft;

        if (spanAlongShaft > 2.0) {
            double xFirstIn = first.robotPosition.x * METERS_TO_INCHES;
            double yFirstIn = first.robotPosition.y * METERS_TO_INCHES;
            double xLastIn  = last.robotPosition.x * METERS_TO_INCHES;
            double yLastIn  = last.robotPosition.y * METERS_TO_INCHES;

            double hx = xLastIn - xFirstIn;
            double hy = yLastIn - yFirstIn;
            double hNorm = Math.hypot(hx, hy);

            if (hNorm < 1e-5) return null;

            double ux = hx / hNorm;
            double uy = hy / hNorm;
            double perpX = -uy;
            double perpY = ux;

            double shaftRobotAngleRad = Math.atan2(hy, hx);
//            double robotHeadingRad = -shaftRobotAngleRad;
            double robotHeadingRad = normalizeAngle(TOWER_SHAFT_FIELD_ANGLE_RAD - shaftRobotAngleRad);

            double sumTowerX = 0, sumTowerY = 0;
            int validProjectionCount = 0;

            double angleRad = Math.toRadians(magnitudeCorrectedAngle);

            for (TagObservation obs : visibleTags) {
                double xIn = obs.robotPosition.x * METERS_TO_INCHES;
                double yIn = obs.robotPosition.y * METERS_TO_INCHES;

                double swingSign = obs.config.isOppositeFace ? -1.0 : 1.0;
                double relativePerpDistance = swingSign * (HORIZONTAL_DISTANCE * Math.cos(angleRad) - VERTICAL_DROP * Math.sin(angleRad));

                sumTowerX += xIn - (ux * obs.config.offsetAlongShaft) - (perpX * relativePerpDistance);
                sumTowerY += yIn - (uy * obs.config.offsetAlongShaft) - (perpY * relativePerpDistance);
                validProjectionCount++;
            }

            if (validProjectionCount > 0) {
                double rToHingeFwd = sumTowerX / validProjectionCount;
                double rToHingeLeft = sumTowerY / validProjectionCount;

                double cosH = Math.cos(robotHeadingRad);
                double sinH = Math.sin(robotHeadingRad);

                double fieldToHingeX = (rToHingeFwd * cosH) - (rToHingeLeft * sinH);
                double fieldToHingeY = (rToHingeFwd * sinH) + (rToHingeLeft * cosH);

                double targetX = activeFieldShaftX - fieldToHingeX;
                double targetY = TOWER_FIELD_Y - fieldToHingeY;

                return new Pose(targetX, targetY, robotHeadingRad);
            }
        }
        return null;
    }

    /**
     * Manually call this method whenever you want to update Pedro Pathing using the latest stored vision pose.
     * Automatically converts center-origin field coordinates into Pedro Pathing's bottom-left origin frame.
     */
    public boolean updatePedroPose(Follower follower) {
        if (follower != null && hasValidPose) {
            // Shift center-origin (0,0 center) to Pedro's bottom-left corner origin (0,0 corner)
            double pedroX = latestVisionX + 72.0;
            double pedroY = latestVisionY + 72.0;

            double pedroHeading = normalizeAngle(latestVisionHeadingRad);

            follower.setPose(new Pose(pedroX, pedroY, pedroHeading));
            return true;
        }
        return false;
    }

    private double evaluateSignedAngle(double rawAngle) {
        if (Math.abs(Math.abs(rawAngle) - TARGET_STATE_MAGNITUDE) <= STATE_TOLERANCE) {
            return Math.copySign(TARGET_STATE_MAGNITUDE, rawAngle);
        }
        return Double.NaN; // Only calculate position if in one of the 2 resting positions
    }

    public HiveState resolveHiveStateRed(double angleDeg) {
        if (Math.abs(Math.abs(angleDeg) - TARGET_STATE_MAGNITUDE) <= STATE_TOLERANCE) {
            return (angleDeg < 0) ? HiveState.REVERSED_TIPPED : HiveState.STARTING;
        }
        return HiveState.IN_BETWEEN_MOVING;
    }

    public HiveState resolveHiveStateBlue(double angleDeg) {
        if (Math.abs(Math.abs(angleDeg) - TARGET_STATE_MAGNITUDE) <= STATE_TOLERANCE) {
            return (angleDeg < 0) ? HiveState.STARTING : HiveState.REVERSED_TIPPED;
        }
        return HiveState.IN_BETWEEN_MOVING;
    }

    private double normalizeAngle(double angleRad) {
        double normalized = angleRad;
        while (normalized > Math.PI) normalized -= 2.0 * Math.PI;
        while (normalized < -Math.PI) normalized += 2.0 * Math.PI;
        return normalized;
    }

    // --- Public Getters for Field State Trackers & Telemetry ---

    public HiveState getRedHiveState() {
        return FieldState.getInstance().getRedHiveState();
    }

    public HiveState getBlueHiveState() {
        return FieldState.getInstance().getBlueHiveState();
    }

    public boolean hasValidPose() {
        return hasValidPose;
    }

    public double getLatestVisionX() {
        return latestVisionX;
    }

    public double getLatestVisionY() {
        return latestVisionY;
    }

    public double getLatestVisionHeadingRad() {
        return latestVisionHeadingRad;
    }

    public Pose getVisionPose() {
        if (hasValidPose)
            return new Pose(latestVisionX, latestVisionY, latestVisionHeadingRad);
        return null;
    }
}

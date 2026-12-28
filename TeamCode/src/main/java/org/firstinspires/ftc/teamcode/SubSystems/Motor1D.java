package org.firstinspires.ftc.teamcode.SubSystems;

import androidx.annotation.NonNull;

import com.qualcomm.robotcore.hardware.DcMotorEx;
import com.qualcomm.robotcore.hardware.DcMotorSimple;
import com.qualcomm.robotcore.hardware.PIDFCoefficients;

import org.firstinspires.ftc.robotcore.external.navigation.AngleUnit;
import org.firstinspires.ftc.robotcore.external.navigation.CurrentUnit;
import org.firstinspires.ftc.teamcode.Cogintilities.MotorInformation;

public class Motor1D {

    private final DcMotorEx motor;
    private final Mode mode;

    // Cached motor specs (avoids repeated MotorConfigurationType lookups)
    private double ticksPerRev;
    private double ticksPerDeg;

    // Cached state to avoid redundant blocking USB/RS-485 bus reads & writes
    private ZeroPowerBehavior zeroPowerBehavior;
    private Direction direction;
    private double maxVelocityRPM = Double.NaN;
    private double targetVelocityRPM = 0.0;

    private double lastCommandedPower = Double.NaN;
    private double lastCommandedVelocityTPS = Double.NaN;
    private int lastTargetPositionTicks = Integer.MIN_VALUE;

    private static final double POWER_EPSILON = 1e-4;
    private static final double VELOCITY_TPS_EPSILON = 0.5;

    public enum ZeroPowerBehavior {
        BRAKE,
        FLOAT;

        public DcMotorEx.ZeroPowerBehavior revert() {
            return this == BRAKE ? DcMotorEx.ZeroPowerBehavior.BRAKE : DcMotorEx.ZeroPowerBehavior.FLOAT;
        }

        public static ZeroPowerBehavior migrate(DcMotorEx.ZeroPowerBehavior behavior) {
            return behavior == DcMotorEx.ZeroPowerBehavior.BRAKE ? BRAKE : FLOAT;
        }

        public void applyTo(@NonNull DcMotorEx motor) {
            motor.setZeroPowerBehavior(revert());
        }

        public static ZeroPowerBehavior pullFrom(@NonNull DcMotorEx motor) {
            return migrate(motor.getZeroPowerBehavior());
        }
    }

    public enum Direction {
        FORWARD,
        REVERSE;

        public Direction inverted() {
            return this == FORWARD ? REVERSE : FORWARD;
        }

        public DcMotorSimple.Direction revert() {
            return this == FORWARD ? DcMotorSimple.Direction.FORWARD : DcMotorSimple.Direction.REVERSE;
        }

        public static Direction migrate(DcMotorSimple.Direction direction) {
            return direction == DcMotorSimple.Direction.FORWARD ? FORWARD : REVERSE;
        }

        public void applyTo(@NonNull DcMotorEx motor) {
            motor.setDirection(revert());
        }

        public static Direction pullFrom(@NonNull DcMotorEx motor) {
            return migrate(motor.getDirection());
        }
    }

    public enum Mode {
        POWER_BASED,
        VELOCITY_BASED,
        POSITION_BASED,
        STOPPED;

        public DcMotorEx.RunMode revert() {
            return switch (this) {
                case POWER_BASED -> DcMotorEx.RunMode.RUN_WITHOUT_ENCODER;
                case VELOCITY_BASED -> DcMotorEx.RunMode.RUN_USING_ENCODER;
                case POSITION_BASED -> DcMotorEx.RunMode.RUN_TO_POSITION;
                default -> DcMotorEx.RunMode.STOP_AND_RESET_ENCODER;
            };
        }

        public static Mode migrate(DcMotorEx.RunMode mode) {
            return switch (mode) {
                case RUN_WITHOUT_ENCODER -> POWER_BASED;
                case RUN_USING_ENCODER -> VELOCITY_BASED;
                case RUN_TO_POSITION -> POSITION_BASED;
                default -> STOPPED;
            };
        }

        public void applyTo(@NonNull DcMotorEx motor) {
            motor.setMode(revert());
        }

        public static Mode pullFrom(@NonNull DcMotorEx motor) {
            return migrate(motor.getMode());
        }
    }

    public Motor1D(@NonNull DcMotorEx motor, @NonNull Mode mode) {
        this.motor = motor;
        this.mode = mode;
        refreshMotorSpecs();
        this.direction = Direction.pullFrom(motor);
        setZeroPowerBehavior(ZeroPowerBehavior.FLOAT);
        reset();
    }

    public Motor1D(@NonNull DcMotorEx motor, @NonNull Mode mode, @NonNull MotorInformation motorInfo) {
        this.motor = motor;
        this.mode = mode;
        adjustMotorInformation(motorInfo);
        this.direction = Direction.pullFrom(motor);
        setZeroPowerBehavior(ZeroPowerBehavior.FLOAT);
        reset();
    }

    private void refreshMotorSpecs() {
        this.ticksPerRev = motor.getMotorType().getTicksPerRev();
        this.ticksPerDeg = this.ticksPerRev / 360.0;
    }

    public void reset() {
        clearCommandCache();
        setModeInternal(Mode.STOPPED);
        setModeInternal(mode);
    }

    private void clearCommandCache() {
        lastCommandedPower = Double.NaN;
        lastCommandedVelocityTPS = Double.NaN;
        lastTargetPositionTicks = Integer.MIN_VALUE;
        targetVelocityRPM = 0.0;
    }

    public void setDirection(@NonNull Direction direction) {
        if (this.direction != direction) {
            direction.applyTo(motor);
            this.direction = direction;
        }
    }

    public Direction getDirection() {
        return direction;
    }

    public void setZeroPowerBehavior(@NonNull ZeroPowerBehavior zeroPowerBehavior) {
        if (this.zeroPowerBehavior != zeroPowerBehavior) {
            zeroPowerBehavior.applyTo(motor);
            this.zeroPowerBehavior = zeroPowerBehavior;
        }
    }

    public ZeroPowerBehavior getZeroPowerBehavior() {
        return zeroPowerBehavior;
    }

    public double getRawPower() {
        if (mode == Mode.POWER_BASED) {
            return Double.isNaN(lastCommandedPower) ? motor.getPower() : lastCommandedPower;
        }
        return Double.NaN;
    }

    public void setRawPower(double power) {
        requireMode(Mode.POWER_BASED);
        if (Double.isNaN(lastCommandedPower) || Math.abs(power - lastCommandedPower) > POWER_EPSILON) {
            motor.setPower(power);
            lastCommandedPower = power;
        }
    }

    public void setTargetPosition(int positionTicks) {
        requireMode(Mode.POSITION_BASED);
        if (positionTicks != lastTargetPositionTicks) {
            motor.setTargetPosition(positionTicks);
            lastTargetPositionTicks = positionTicks;
        }
    }

    public void setTargetPosition(double position, @NonNull AngleUnit unit) {
        setTargetPosition(degToTicks(unit.getUnnormalized().toDegrees(position)));
    }

    public double getTargetPosition() {
        if (mode == Mode.POSITION_BASED) {
            if (lastTargetPositionTicks == Integer.MIN_VALUE) {
                lastTargetPositionTicks = motor.getTargetPosition();
            }
            return lastTargetPositionTicks;
        }
        return Double.NaN;
    }

    public double getTargetPosition(@NonNull AngleUnit unit) {
        if (mode == Mode.POSITION_BASED) {
            double ticks = getTargetPosition();
            return unit.getUnnormalized().fromDegrees(ticksToDeg(ticks));
        }
        return Double.NaN;
    }

    public int getCurrentPosition() {
        return motor.getCurrentPosition();
    }

    public double getCurrentPosition(@NonNull AngleUnit unit) {
        return unit.getUnnormalized().fromDegrees(ticksToDeg(motor.getCurrentPosition()));
    }

    public boolean atTarget(int currentTicks, int toleranceTicks) {
        requireMode(Mode.POSITION_BASED);
        int target = (int) getTargetPosition();
        return Math.abs(target - currentTicks) <= toleranceTicks;
    }

    private void setModeInternal(@NonNull Mode targetMode) {
        motor.setPower(0);
        motor.setVelocity(0);
        int currentPos = motor.getCurrentPosition();
        motor.setTargetPosition(currentPos);
        targetMode.applyTo(motor);

        switch (targetMode) {
            case POWER_BASED:
            case VELOCITY_BASED:
                motor.setPower(0);
                lastCommandedPower = 0.0;
                lastCommandedVelocityTPS = 0.0;
                break;
            case POSITION_BASED:
                motor.setPower(1.0);
                lastCommandedPower = 1.0;
                lastTargetPositionTicks = currentPos;
                break;
            case STOPPED:
                break;
        }
    }

    public Mode getMode() {
        return mode;
    }

    public boolean isBusy() {
        return motor.isBusy();
    }

    public void enable() {
        motor.setMotorEnable();
    }

    public void disable() {
        motor.setMotorDisable();
    }

    public boolean isEnabled() {
        return motor.isMotorEnabled();
    }

    public void setVelocity(double ticksPerSecond) {
        requireMode(Mode.VELOCITY_BASED);
        if (Double.isNaN(lastCommandedVelocityTPS)
                || Math.abs(ticksPerSecond - lastCommandedVelocityTPS) > VELOCITY_TPS_EPSILON) {
            motor.setVelocity(ticksPerSecond);
            lastCommandedVelocityTPS = ticksPerSecond;
            targetVelocityRPM = (ticksPerSecond / ticksPerRev) * 60.0;
        }
    }

    public void setVelocityRPM(double velocityRPM) {
        requireMode(Mode.VELOCITY_BASED);
        double ticksPerSecond = (velocityRPM / 60.0) * ticksPerRev;
        if (Double.isNaN(lastCommandedVelocityTPS)
                || Math.abs(ticksPerSecond - lastCommandedVelocityTPS) > VELOCITY_TPS_EPSILON) {
            motor.setVelocity(ticksPerSecond);
            lastCommandedVelocityTPS = ticksPerSecond;
            targetVelocityRPM = velocityRPM;
        }
    }

    public double getTargetVelocityRPM() {
        return targetVelocityRPM;
    }

    public void setMaxVelocityRPM(double velocityRPM) {
        requireMode(Mode.POSITION_BASED);
        maxVelocityRPM = velocityRPM;
        double ticksPerSecond = (velocityRPM / 60.0) * ticksPerRev;
        if (Double.isNaN(lastCommandedVelocityTPS)
                || Math.abs(ticksPerSecond - lastCommandedVelocityTPS) > VELOCITY_TPS_EPSILON) {
            motor.setVelocity(ticksPerSecond);
            lastCommandedVelocityTPS = ticksPerSecond;
        }
    }
    public double getMaxVelocityRPM() {
        if (Double.isNaN(maxVelocityRPM)) {
            maxVelocityRPM = motor.getMotorType().getMaxRPM();
        }
        return maxVelocityRPM;
    }
    public void setVelocityFractional(double fraction) {
        requireMode(Mode.VELOCITY_BASED);
        if (Double.isNaN(lastCommandedPower) || Math.abs(fraction - lastCommandedPower) > POWER_EPSILON) {
            motor.setPower(fraction);
            lastCommandedPower = fraction;
        }
    }
    public double getVelocity() {
        return motor.getVelocity();
    }
    public double getVelocityRPM() {
        return (motor.getVelocity() / ticksPerRev) * 60.0;
    }
    public void setVelocityPIDFCoefficients(double p, double i, double d, double f) {
        if (mode == Mode.VELOCITY_BASED || mode == Mode.POSITION_BASED) {
            motor.setVelocityPIDFCoefficients(p, i, d, f);
        } else {
            throw new IllegalStateException("Invalid Mode for operation: " + mode);
        }
    }
    public void setVelocityPIDFCoefficients(PIDFCoefficients pidfCoefficients) {
        if (mode == Mode.VELOCITY_BASED || mode == Mode.POSITION_BASED) {
            motor.setPIDFCoefficients(DcMotorEx.RunMode.RUN_USING_ENCODER, pidfCoefficients);
        } else {
            throw new IllegalStateException("Invalid Mode for operation: " + mode);
        }
    }
    public PIDFCoefficients getVelocityPIDFCoefficients() {
        if (mode == Mode.VELOCITY_BASED || mode == Mode.POSITION_BASED) {
            return motor.getPIDFCoefficients(DcMotorEx.RunMode.RUN_USING_ENCODER);
        }
        return null;
    }
    public void setPositionPCoefficient(double p) {
        requireMode(Mode.POSITION_BASED);
        motor.setPositionPIDFCoefficients(p);
    }
    public double getPositionPCoefficient() {
        if (mode == Mode.POSITION_BASED) {
            return motor.getPIDFCoefficients(DcMotorEx.RunMode.RUN_TO_POSITION).p;
        }
        return Double.NaN;
    }
    public void setTargetPositionTolerance(int tolerance) {
        requireMode(Mode.POSITION_BASED);
        motor.setTargetPositionTolerance(tolerance);
    }
    public void setTargetPositionTolerance(double tolerance, @NonNull AngleUnit unit) {
        setTargetPositionTolerance(degToTicks(unit.getUnnormalized().toDegrees(tolerance)));
    }
    public double getTargetPositionTolerance() {
        if (mode == Mode.POSITION_BASED) {
            return motor.getTargetPositionTolerance();
        }
        return Double.NaN;
    }
    public double getTargetPositionTolerance(@NonNull AngleUnit unit) {
        if (mode == Mode.POSITION_BASED) {
            int ticks = motor.getTargetPositionTolerance();
            return unit.getUnnormalized().fromDegrees(ticksToDeg(ticks));
        }
        return Double.NaN;
    }
    public double getCurrent(CurrentUnit unit) {
        return motor.getCurrent(unit);
    }
    public void adjustMotorInformation(MotorInformation motorInfo) {
        motorInfo.adjustMotor(motor);
        refreshMotorSpecs();
    }
    public double ticksToDeg(double ticks) {
        return ticks / ticksPerDeg;
    }
    public int degToTicks(double degrees) {
        return (int) Math.round(degrees * ticksPerDeg);
    }
    public double getTicksPerRev() {
        return ticksPerRev;
    }
    public double getTicksPerDeg() {
        return ticksPerDeg;
    }
    public double DPStoRPM(double dps) {
        return dps / 6.0;
    }
    public double RPMtoDPS(double rpm) {
        return rpm * 6.0;
    }
    private void requireMode(Mode expected) {
        if (this.mode != expected) {
            throw new IllegalStateException("Invalid Mode for operation: " + this.mode);
        }
    }
}


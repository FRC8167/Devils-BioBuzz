package org.firstinspires.ftc.teamcode.SubSystems;

import com.qualcomm.robotcore.hardware.Gamepad;
import com.qualcomm.robotcore.util.Range;
import com.seattlesolvers.solverslib.command.CommandBase;
import com.seattlesolvers.solverslib.command.SubsystemBase;

import org.firstinspires.ftc.robotcore.external.navigation.AngleUnit;

import com.seattlesolvers.solverslib.hardware.motors.Motor;
import com.seattlesolvers.solverslib.hardware.motors.MotorEx;

/**
 * MecanumDrive Subsystem
 * Handles low-level motor control and odometry updates.
 * Operator input handled in a separate DriveCommand.
 */
public class  MecanumDrive extends SubsystemBase {

    private final MotorEx frontLeft, backLeft, frontRight, backRight;

    private double controlAuthority;
    private final double DEGRADE_AUTHORITY = 0.35;
    private final double MAX_AUTHORITY = 0.80;


    /**
     *
     * @param leftFront
     * @param leftRear
     * @param rightFront
     * @param rightRear
     */
    public MecanumDrive(MotorEx leftFront, MotorEx leftRear, MotorEx rightFront, MotorEx rightRear) {

        this.frontLeft = leftFront;
        this.backLeft = leftRear;
        this.frontRight = rightFront;
        this.backRight = rightRear;

        // Set motor directions
        frontLeft.setInverted(true);
        backLeft.setInverted(true);
        frontRight.setInverted(false);
        backRight.setInverted(false);

        frontRight.setRunMode(Motor.RunMode.RawPower);
        frontLeft.setRunMode(Motor.RunMode.RawPower);
        backLeft.setRunMode(Motor.RunMode.RawPower);
        backRight.setRunMode(Motor.RunMode.RawPower);

        controlAuthority = MAX_AUTHORITY;

        // Initialize motors
        setMotorPower(0, 0, 0, 0);

        register();
    }


    /**
     * Apply mecanum powers
     *
     * @param driveCmd  forward/back
     * @param strafeCmd left/right
     * @param turnCmd   rotation
     */
    public void drive(double driveCmd, double strafeCmd, double turnCmd) {

        double drive = driveCmd * controlAuthority;
        double strafe = strafeCmd * controlAuthority;
        double turn = turnCmd * controlAuthority;

        double denominator = Math.max(Math.abs(drive) + Math.abs(strafe) + Math.abs(turn), 1);

        double frontLeftPower = (drive + strafe + turn) / denominator;
        double backLeftPower = (drive - strafe + turn) / denominator;
        double frontRightPower = (drive - strafe - turn) / denominator;
        double backRightPower = (drive + strafe - turn) / denominator;

        setMotorPower(frontLeftPower, frontRightPower, backLeftPower, backRightPower);
    }


    /**
     * Drive with a constant heading
     *
     * @param driveCmd          Drive command (FWD/REV) from Joystick Input
     * @param strafeCmd         Strafe command from Joystick Input
     * @param turnCmd           Turn command from Joystick Input
     * @param cmdHeadingDeg     Desired Heading to Maintain
     * @param currentHeading    Robots Current Heading
     */
    public void driveWithHeading(double driveCmd, double strafeCmd, double turnCmd, double cmdHeadingDeg, double currentHeading) {

        double error, newTurnCmd;
        double headingCourseGain = 0.1;
        double feedForwardGain = 0;

        error = cmdHeadingDeg - currentHeading;

        /* Need Angle Wrap calculation to ensure turning the shortest distance */
        while (error > 180) {
            error -= 2 * 180;
        }
        while (error < -180) {
            error += 2 * 180;
        }

        if (error >= 10 && error < 30) {     // Limit PID control range to +/- 30 degrees of target to eliminate angle wrap
            newTurnCmd = Range.clip(headingCourseGain * error, -1.0, 1.0);
        } else newTurnCmd = turnCmd;

        newTurnCmd += (newTurnCmd > 0) ? feedForwardGain : -feedForwardGain;

        drive(driveCmd, strafeCmd, newTurnCmd);
    }


    /**
     * his routine drives the robot field relative
     *
     * @param forward
     * @param right
     * @param rotate
     * @param currentHeading
     */
    public void driveFieldRelative(double forward, double right, double rotate, double currentHeading) {
        // First, convert direction being asked to drive to polar coordinates
        double theta = Math.atan2(forward, right);
        double r = Math.hypot(right, forward);

        // Second, rotate angle by the angle the robot is pointing
        theta = AngleUnit.normalizeRadians(theta - currentHeading);
//                imu.getRobotYawPitchRollAngles().getYaw(AngleUnit.RADIANS));

        // Third, convert back to cartesian
        double newForward = r * Math.sin(theta);
        double newRight = r * Math.cos(theta);

        // Finally, call the drive method with robot relative forward and right amounts
        drive(newForward, newRight, rotate);
    }


    /**
     * Low-level method: set motor power directly
     */
    public void setMotorPower(double lf, double rf, double lr, double rr) {
        frontLeft.set(lf);
        frontRight.set(rf);
        backLeft.set(lr);
        backRight.set(rr);
    }


    @Override
    public void periodic() {

    }


    public void enableSnailDrive() {
        controlAuthority = DEGRADE_AUTHORITY;
    }

    public void disableSnailDrive() {
        controlAuthority = MAX_AUTHORITY;
    }

    public double getControlAuthority() {
        return controlAuthority;
    }

    public void setDefaultCmdGamepad(Gamepad gamepad) {
        setDefaultCommand(new DriveCommand(gamepad));
    }

    public class DriveCommand extends CommandBase {

        private final MecanumDrive drive = MecanumDrive.this;
        private final Gamepad gamepad;

        public DriveCommand(Gamepad gamepad) {
            this.gamepad = gamepad;
            addRequirements(drive);
        }

        @Override
        public void execute() {

            // Read sticks
            double forward = -gamepad.left_stick_y;  // forward/backward
            double strafe  = gamepad.left_stick_x;  // left/right
            double turn    = 0.75 * gamepad.right_stick_x; // rotation (Adjusted for precision)

            // Apply deadzone
            if (Math.abs(forward) < 0.05) forward = 0;
            if (Math.abs(strafe) < 0.05) strafe = 0;
            if (Math.abs(turn) < 0.05) turn = 0;

            // Call subsystem drive method
            drive.drive(forward, strafe, turn);
        }

        @Override
        public boolean isFinished() {
            return false; // TeleOp runs continuously
        }

        @Override
        public void end(boolean interrupted) {
            drive.drive(0,0,0); // stop motors
        }
    }

}
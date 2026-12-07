package org.firstinspires.ftc.teamcode;

import com.qualcomm.robotcore.eventloop.opmode.LinearOpMode;
import com.qualcomm.robotcore.eventloop.opmode.TeleOp;
import com.qualcomm.robotcore.hardware.CRServo;
import com.qualcomm.robotcore.hardware.DcMotor;
import com.qualcomm.robotcore.hardware.DcMotorEx;
import com.qualcomm.robotcore.hardware.DcMotorSimple;
import com.qualcomm.robotcore.hardware.Servo;
import com.seattlesolvers.solverslib.hardware.motors.Motor;
import com.seattlesolvers.solverslib.hardware.motors.MotorEx;
import com.seattlesolvers.solverslib.hardware.servos.ServoEx;
import com.bylazar.telemetry.PanelsTelemetry;
import com.bylazar.telemetry.TelemetryManager;
import com.bylazar.configurables.annotations.Configurable;

@Configurable
@TeleOp(name = "TestAll")
public class TestAll extends LinearOpMode {

    // Define the three states abd then the variable tracking thema
    private enum IntakeState {
        FORWARD,
        REVERSE,
        STOPPED,
        SLOWFORWARD
    }

    private IntakeState currentMode = IntakeState.STOPPED;

    private TelemetryManager panelsTelemetry = PanelsTelemetry.INSTANCE.getTelemetry();
    public static double kP = 1.31068;//2
    public static double kI = 0.131068;//0
    public static double kD = 0.0;//0
    public static double kF = 13.1068;//13
    boolean pollenShooterHasAlerted = false;

    @Override
    public void runOpMode() throws InterruptedException {

        //Flower Tube Wheel
//        CRServo intakeServoR = hardwareMap.get(CRServo.class, "intakeServoR");
//        intakeServoR.setDirection(DcMotorSimple.Direction.FORWARD);
//        double speed = 1;

        Servo pollenGate = hardwareMap.get(Servo.class, "pollenGate");
        Servo nectarGate = hardwareMap.get(Servo.class, "nectarGate");
        pollenGate.setPosition(0.3);
        nectarGate.setPosition(0.4);

        //Intake
        DcMotorEx intakeMotor = hardwareMap.get(DcMotorEx.class, "intake");
        intakeMotor.setDirection(DcMotorSimple.Direction.REVERSE);
        double fSpeed = 0.7;
        double slowSpeed = 0.6;
        double rSpeed = -0.5;
        double noSpeed = 0.0;
        intakeMotor.setPower(0);

        //Shooter
        DcMotorEx nectarShooterMotor = hardwareMap.get(DcMotorEx.class, "nectarShooter");
        DcMotorEx pollenShooterMotor = hardwareMap.get(DcMotorEx.class, "pollenShooter");
        nectarShooterMotor.setZeroPowerBehavior(DcMotor.ZeroPowerBehavior.FLOAT);
        nectarShooterMotor.setDirection(DcMotorSimple.Direction.REVERSE);
//        nectarShooterMotor.setMode(DcMotor.RunMode.STOP_AND_RESET_ENCODER);
        nectarShooterMotor.setMode(DcMotor.RunMode.RUN_USING_ENCODER);
//        nectarShooterMotor.setMode(DcMotor.RunMode.RUN_WITHOUT_ENCODER);
        nectarShooterMotor.setVelocityPIDFCoefficients(kP, kI, kD, kF);



        pollenShooterMotor.setZeroPowerBehavior(DcMotor.ZeroPowerBehavior.FLOAT);
        pollenShooterMotor.setDirection(DcMotorSimple.Direction.FORWARD);
//        pollenShooterMotor.setMode(DcMotor.RunMode.STOP_AND_RESET_ENCODER);
        pollenShooterMotor.setMode(DcMotor.RunMode.RUN_USING_ENCODER);
//        pollenShooterMotor.setMode(DcMotor.RunMode.RUN_WITHOUT_ENCODER);
//

//        pollenShooterMotor.setVelocityPIDFCoefficients(2, 0.5, 0, 13);
//        nectarShooterMotor.setVelocityPIDFCoefficients(2, 0.5, 0, 13);
        double lastP = kP, lastI = kI, lastD = kD, lastF = kF;
        pollenShooterMotor.setVelocityPIDFCoefficients(kP, kI, kD, kF);
//        nectarShooterMotor.setVelocityPIDFCoefficients(2, 0, 0, 13);


        pollenShooterMotor.setPower(0);
        nectarShooterMotor.setPower(0);
        double pollenRPM = 0;
        double nectarRPM = 0;
        double targetPollenRPM = 3400;
        double pollenReadyVelocity = targetPollenRPM*28/60;
        double targetNectarRPM = 3000;


        //Drivetrain
        MotorEx driveMotorRF = new MotorEx(hardwareMap, "RightFront").setCachingTolerance(0.01);
        MotorEx driveMotorLF = new MotorEx(hardwareMap, "LeftFront").setCachingTolerance(0.01);
        MotorEx driveMotorLR = new MotorEx(hardwareMap, "LeftRear").setCachingTolerance(0.01);
        MotorEx driveMotorRR = new MotorEx(hardwareMap, "RightRear").setCachingTolerance(0.01);
        driveMotorLF.setInverted(true);
        driveMotorLR.setInverted(true);
        driveMotorRF.setInverted(false);  //changed 10-27
        driveMotorRR.setInverted(false);


        driveMotorRF.setRunMode(Motor.RunMode.RawPower);
        driveMotorLF.setRunMode(Motor.RunMode.RawPower);
        driveMotorLR.setRunMode(Motor.RunMode.RawPower);
        driveMotorRR.setRunMode(Motor.RunMode.RawPower);

        //Initialize drive wheels to zero
        driveMotorRF.set(0.0);
        driveMotorLF.set(0.0);
        driveMotorRR.set(0.0);
        driveMotorLR.set(0.0);



        waitForStart();
        while (opModeIsActive()) {
            //Change input states according to gamepad buttons pressed
//            if (gamepad2.rightTriggerWasPressed()) {
//                nectarGate.setPosition(0.2);
//            }
//            if (gamepad2.rightTriggerWasReleased()) {
//                nectarGate.setPosition(0.0);
//            }

//            pollenShooterMotor.setVelocityPIDFCoefficients(kP, kI, kD, kF);


            //For testing raw power


            if (gamepad2.backWasPressed()) {
                pollenGate.setPosition(0.0);
            } if (gamepad2.backWasReleased()) {
                pollenGate.setPosition(0.3);
            }

            if (gamepad2.startWasPressed()) {
                nectarGate.setPosition(0.0);
            } if (gamepad2.startWasReleased()) {
                nectarGate.setPosition(0.4);
            }

            if (gamepad2.aWasPressed()) {
                if (currentMode == IntakeState.FORWARD) {
                    currentMode = IntakeState.STOPPED; // If already running forward, stop it
                } else {
                    currentMode = IntakeState.FORWARD; // Otherwise, turn it forward
                }
            }

            else if (gamepad2.yWasPressed()) {
                if (currentMode == IntakeState.SLOWFORWARD) {
                    currentMode = IntakeState.STOPPED; // If already running forward, stop it
                } else {
                    currentMode = IntakeState.SLOWFORWARD; // Otherwise, turn it forward
                }
            }
            else if (gamepad2.bWasPressed()) {
                if (currentMode == IntakeState.REVERSE) {
                    currentMode = IntakeState.STOPPED; // If already reversing, stop it
                } else {
                    currentMode = IntakeState.REVERSE; // Otherwise, turn it to reverse
                }
            }

            double maxRPM = 5500; // capped below 6000 RPM max

            if (gamepad2.leftBumperWasPressed()) {
//                pollenShooterMotor.setPower(1.0);
                pollenShooterMotor.setVelocity(targetPollenRPM / 60.0 * 28.0);
                pollenRPM = targetPollenRPM;
//                if (Math.abs(pollenShooterMotor.getVelocity()) >= 3000) {
//                    telemetry.speak("Ready");
                    //gamepad2.rumble(200);
//                    pollenShooterHasAlerted = true;
                }
             //else {
//                pollenShooterMotor.setPower(0);
//                pollenShooterHasAlerted = false; // Reset when you stop spinning
//            }

//                pollenRPM = Math.min(maxRPM, pollenRPM + 500);
//                pollenShooterMotor.setVelocity(pollenRPM * 28.0);


            if (gamepad2.rightBumperWasPressed()) {
//                nectarShooterMotor.setPower(1.0);
                nectarShooterMotor.setVelocity(targetNectarRPM / 60.0 * 28.0);
                nectarRPM = targetNectarRPM;
//                pollenRPM = Math.max(0, pollenRPM - 500);
//                pollenShooterMotor.setVelocity(pollenRPM * 28.0);
            }
//
//            if (gamepad2.dpadUpWasPressed()) {
//                nectarShooterMotor.setPower(0.82);

//                nectarRPM = Math.min(maxRPM, nectarRPM + 500);
//                nectarShooterMotor.setVelocity(nectarRPM / 60.0 * 28.0);
//            }

//            if (gamepad2.dpadDownWasPressed()) {
//                nectarRPM = Math.max(0, nectarRPM - 500);
//                nectarShooterMotor.setVelocity(nectarRPM / 60.0 * 28.0);
//            }

            if (gamepad2.xWasPressed()) {
                pollenRPM = 0;
                nectarRPM = 0;
                pollenShooterMotor.setVelocity(0);
                nectarShooterMotor.setVelocity(0);
            }

//            double actualRPM = pollenShooterMotor.getVelocity() / 28.0 * 60.0;
//            telemetry.addData("Open Loop RPM", actualRPM);
            telemetry.addData("Pollen Target RPM", pollenRPM);
            telemetry.addData("Pollen Actual RPM", pollenShooterMotor.getVelocity() / 28.0 * 60.0);
            telemetry.addData("Encoder counts:  ", pollenShooterMotor.getCurrentPosition());
            telemetry.addData("Nectar Target RPM", nectarRPM);
            telemetry.addData("Nectar Actual RPM", nectarShooterMotor.getVelocity() / 28.0 * 60.0);
            telemetry.addData("kF:  ", kF);
            telemetry.update();
            double drive = -gamepad1.left_stick_y;
            double strafe = gamepad1.left_stick_x * 1.1;
            double turn = gamepad1.right_stick_x;


            double denominator = Math.max(Math.abs(drive) + Math.abs(strafe) + Math.abs(turn), 1);

            double frontLeftPower = (drive + strafe + turn)/denominator;
            double backLeftPower = (drive - strafe + turn)/denominator;
            double frontRightPower = (drive - strafe - turn)/denominator;
            double backRightPower = (drive + strafe - turn)/denominator;



            // Set the speeds to set the speeds according to the state
            if (currentMode == IntakeState.FORWARD) {
                intakeMotor.setPower(fSpeed);
            }
            else if (currentMode == IntakeState.SLOWFORWARD){
                intakeMotor.setPower(slowSpeed);
            }
            else if (currentMode == IntakeState.REVERSE) {
                intakeMotor.setPower(rSpeed);
            } else {
                intakeMotor.setPower(noSpeed);
            }


            driveMotorRF.set(frontRightPower);
            driveMotorLF.set(frontLeftPower);
            driveMotorRR.set(backRightPower);
            driveMotorLR.set(backLeftPower);


            panelsTelemetry.addData("Pollen Target RPM", pollenRPM);
            panelsTelemetry.addData("Pollen Actual RPM", pollenShooterMotor.getVelocity() / 28.0 * 60.0);
            panelsTelemetry.update();
        }

    }
    }



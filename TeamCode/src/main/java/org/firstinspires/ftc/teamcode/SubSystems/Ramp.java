package org.firstinspires.ftc.teamcode.SubSystems;

import com.qualcomm.robotcore.hardware.Servo;
import com.qualcomm.robotcore.util.ElapsedTime;
import com.seattlesolvers.solverslib.command.Command;
import com.seattlesolvers.solverslib.command.CommandBase;
import com.seattlesolvers.solverslib.command.InstantCommand;
import com.seattlesolvers.solverslib.command.SubsystemBase;

import org.firstinspires.ftc.teamcode.Robot.TeamConstants;

public class Ramp extends SubsystemBase {
    private final Servo1D gateServo;


    public Ramp(Servo servo) {
        gateServo = new Servo1D(servo, 0.52, 0.52, 0.79, true); //was .8 and .55
        register();
    }

    public void setPosition(double position) {
        gateServo.setPosition(position);
    }

    public InstantCommand setPositionInstantCommand(double position) {
        return new InstantCommand(
                () -> gateServo.setPosition(position)
        );
    }

    public InstantCommand toggleInstantCommand() {
        return new InstantCommand(
                () -> {
                    if (gateServo.servoPos() == 0.52) {//TODO: Make constant
                        gateServo.setPosition(0.79);
                    } else if (gateServo.servoPos() == 0.79) {
                        gateServo.setPosition(0.52);
                    }
                }
        );
    }

    public InstantCommand disableInstantCommand() {
        return new InstantCommand(
                gateServo::disable
        );
    }

    public InstantCommand enableInstantCommand() {
        return new InstantCommand(
                gateServo::enable
        );
    }

    public Command setPositionCommand(double position) {
        return new SetPositionCommand(position);
    }

//    public Command openGateCommand() {
//        return new SetPositionCommand(TeamConstants.GATE_OPEN_POSITION);
//    }
//
//    public Command closeGateCommand() {
//        return new SetPositionCommand(TeamConstants.GATE_CLOSED_POSITION);
//    }

    public class SetPositionCommand extends CommandBase {
        private final ElapsedTime timer = new ElapsedTime();
        private double durationSeconds = 3; //TODO: Confirm default duration (or make dynamic)

        private final Ramp ramp = Ramp.this;
        private final double position;

        public SetPositionCommand(double position) {
            this.position = position;
            addRequirements(ramp);
        }

        public SetPositionCommand(double position, double durationSeconds) {
            this(position);
            this.durationSeconds = durationSeconds;
        }

        @Override
        public void initialize() {
            ramp.setPosition(position);
            timer.reset();
        }

        @Override
        public boolean isFinished() {
            return timer.seconds() >= durationSeconds;
        }

    }
}
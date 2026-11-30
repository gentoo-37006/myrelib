package org.firstinspires.ftc.teamcode.opmode

import gentoo.myrelib.input.GamepadTriggers
import gentoo.myrelib.math.Pose
import gentoo.myrelib.opmode.Teleop
import gentoo.myrelib.util.Alliance
import org.firstinspires.ftc.teamcode.action.ClawActions
import org.firstinspires.ftc.teamcode.robot.Robot

// Initialize the sandbox robot before Teleop looks up the singleton.
abstract class BasicTeleop(alliance: Alliance) : Teleop(Robot.run { alliance })

open class TestTeleOp(alliance: Alliance) : BasicTeleop(alliance) {
    override val startPose = Alliance.BLUE to Pose(0.0, 0.0)

    override fun driverBindings(gamepad: GamepadTriggers) {
        gamepad.a.onChange(ClawActions.HOLD_OPEN)
    }

    override fun operatorBindings(gamepad: GamepadTriggers) = Unit

    override fun playTick() {
        telemetry.addData("Claw (hold A to open)", Robot.claw.state)
    }
}

package org.firstinspires.ftc.teamcode.opmode

import gentoo.myrelib.input.GamepadTriggers
import gentoo.myrelib.math.Pose
import gentoo.myrelib.opmode.Teleop
import gentoo.myrelib.util.Alliance
import org.firstinspires.ftc.teamcode.Robot
import org.firstinspires.ftc.teamcode.action.ClawActions

abstract class BasicTeleop(alliance: Alliance) : Teleop(alliance)

open class TestTeleOp(alliance: Alliance) : BasicTeleop(alliance) {
    override val startPose = Alliance.BLUE to Pose(0.0, 0.0)

    override fun GamepadTriggers.driverBindings() {
        a.whileTrue(ClawActions.HOLD_OPEN)
    }

    override fun GamepadTriggers.operatorBindings() {
    }

    override fun playTick() {
        telemetry.addData("Claw (hold A to open)", Robot.claw.state)
    }
}

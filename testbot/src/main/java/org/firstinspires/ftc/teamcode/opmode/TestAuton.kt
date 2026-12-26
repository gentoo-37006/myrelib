package org.firstinspires.ftc.teamcode.opmode

import gentoo.myrelib.opmode.RobotOpMode
import gentoo.myrelib.opmode.annotation.Auton
import gentoo.myrelib.pathing.BakedAutonSequence
import gentoo.myrelib.util.Alliance
import org.firstinspires.ftc.teamcode.Robot

@Auton
abstract class TestAuton(final override val alliance: Alliance) : RobotOpMode(alliance) {
    private lateinit var sequence: BakedAutonSequence
    protected abstract fun buildSequence(): BakedAutonSequence

    override fun initStart() {
        sequence = buildSequence()
        Robot.motion.setPose(sequence.startPose)
    }

    override fun playStart() = sequence.start()

    override fun playTick() {
        telemetry.addData("Step", sequence.actionIndex)
    }
}

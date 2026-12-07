package org.firstinspires.ftc.teamcode.robot

import com.qualcomm.robotcore.eventloop.opmode.OpMode
import gentoo.myrelib.hardware.HardwareAccess
import gentoo.myrelib.component.ComponentConfig
import gentoo.myrelib.recording.MatchRecorder
import gentoo.myrelib.robot.BaseRobot
import gentoo.myrelib.robot.BaseRobotInstance
import gentoo.myrelib.robot.Context
import gentoo.myrelib.robot.FollowerFactory
import gentoo.myrelib.util.Alliance
import org.firstinspires.ftc.teamcode.component.Claw

class RobotInstance(context: Context) : BaseRobotInstance(context) {
    val claw by component(::Claw)
}

object RobotConfig : ComponentConfig() {
    override fun componentBindings() = bind(
        RobotInstance::motion to true,
        RobotInstance::claw to false
    )
}

/** A consumer-owned singleton, independent of any real season or drivetrain. */
object Robot : BaseRobot<RobotInstance>() {
    override val config = RobotConfig
    override val robotFactory = ::RobotInstance
    override val followerFactory: FollowerFactory = {
        error("Test TeamCode has no drivetrain; supply a Pedro follower before enabling motion")
    }
    override val WIDTH = 16.0
    override val LENGTH = 16.0

    val claw get() = instance.claw

    override fun configureRecording(recorder: MatchRecorder) {
        recorder.addState("claw") { claw.state }
    }

    /** Exercises full lifecycle and scheduling without an Android app context. */
    fun startOpModeForTest(
        opMode: OpMode,
        alliance: Alliance = Alliance.BLUE,
        hardware: HardwareAccess = HardwareAccess.empty(),
        componentConfig: ComponentConfig = config
    ) {
        startOpMode(opMode, alliance, hardware, componentConfig, followerFactory)
    }
}

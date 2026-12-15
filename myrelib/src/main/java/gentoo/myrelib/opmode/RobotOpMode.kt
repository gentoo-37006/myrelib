package gentoo.myrelib.opmode

import gentoo.myrelib.component.ComponentConfig
import gentoo.myrelib.robot.BaseRobot
import gentoo.myrelib.robot.RobotSession
import gentoo.myrelib.util.Alliance

/** Opmode execution with a fresh set of components constructed during INIT. */
abstract class RobotOpMode(
    open val alliance: Alliance?,
    private val robotConfig: ComponentConfig = BaseRobot.INSTANCE.config
) : OpMode() {
    private val robot = BaseRobot.INSTANCE
    private var activeSession: RobotSession? = null

    override fun initStartPre() {
        activeSession = robot.startOpMode(this, alliance, robotConfig)
        robot.startRecording()
    }

    final override fun initStartPost() = robot.recordState(force = true)
    override fun initTickPre() = robot.components.tickComponents()
    final override fun initTickPost() = robot.recordState()

    override fun playStartPre() = robot.start()
    override fun playTickPre() = robot.components.tickComponents()
    final override fun playTickPost() = robot.recordState()

    final override fun playStopPre() {
        if(robot.isInited && robot.session === activeSession) robot.recordState(force = true)
    }

    override fun cleanup() {
        val curSession = activeSession ?: return
        try {
            robot.reset(curSession)
        }
        finally {
            activeSession = null
        }
    }
}

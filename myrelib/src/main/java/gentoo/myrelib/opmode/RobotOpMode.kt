package gentoo.myrelib.opmode

import gentoo.myrelib.robot.BaseRobot
import gentoo.myrelib.robot.RobotSession
import gentoo.myrelib.util.Alliance

/** Opmode execution with persistent robot components attached during INIT. */
abstract class RobotOpMode(
    open val alliance: Alliance? = null
) : OpMode() {
    private val robot = BaseRobot.INSTANCE
    private var attachedSession: RobotSession? = null

    override fun initStartPre() {
        attachedSession = robot.startOpMode(this, alliance, robot.config)
        robot.startRecording()
    }

    final override fun initStartPost() = robot.recordState(force = true)
    override fun initTickPre() = robot.components.tickComponents()
    final override fun initTickPost() = robot.recordState()

    override fun playStartPre() = robot.start()
    override fun playTickPre() = robot.components.tickComponents()
    final override fun playTickPost() = robot.recordState()

    final override fun playStopPre() {
        if(robot.isInited && robot.session === attachedSession) robot.recordState(force = true)
    }

    override fun cleanup() {
        val curSession = attachedSession ?: return
        try {
            robot.reset(curSession)
        }
        finally {
            attachedSession = null
        }
    }
}

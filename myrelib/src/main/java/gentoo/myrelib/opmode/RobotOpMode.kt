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
    }

    final override fun initTickPre() = robot.components.tick()
    final override fun playStartPre() = robot.start()
    override fun playTickPre() = robot.components.tick()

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

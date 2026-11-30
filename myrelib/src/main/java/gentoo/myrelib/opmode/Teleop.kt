package gentoo.myrelib.opmode

import gentoo.myrelib.input.FtcInputBindings
import gentoo.myrelib.input.GamepadTriggers
import gentoo.myrelib.math.Pose
import gentoo.myrelib.opmode.annotation.Teleop
import gentoo.myrelib.robot.BaseRobot
import gentoo.myrelib.util.Alliance
import gentoo.myrelib.util.cleanupAll

/** Driver-controlled opmode with per-run gamepad bindings. */
@Teleop
abstract class Teleop(
    final override val alliance: Alliance,
) : RobotOpMode(alliance) {
    protected lateinit var inputs: FtcInputBindings
        private set

    protected abstract val startPose: Pair<Alliance, Pose>

    final override fun initStartPre() {
        super.initStartPre()
        inputs = FtcInputBindings(gamepad1, gamepad2)
        driverBindings(inputs.driver)
        operatorBindings(inputs.operator)

        val (poseAlliance, pose) = startPose
        BaseRobot.INSTANCE.motion.setPose(if(poseAlliance == alliance) pose else pose.invert())
    }

    protected abstract fun driverBindings(gamepad: GamepadTriggers)

    protected abstract fun operatorBindings(gamepad: GamepadTriggers)

    final override fun playTickPre() {
        inputs.poll()
        super.playTickPre()
    }

    final override fun cleanup() {
        cleanupAll({ if(::inputs.isInitialized) inputs.clear() }, { super.cleanup() })
    }
}

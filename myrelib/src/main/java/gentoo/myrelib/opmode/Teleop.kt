package gentoo.myrelib.opmode

import gentoo.myrelib.input.FtcInputBindings
import gentoo.myrelib.input.GamepadTriggers
import gentoo.myrelib.math.Pose
import gentoo.myrelib.opmode.annotation.Teleop
import gentoo.myrelib.robot.BaseRobot
import gentoo.myrelib.util.Alliance
import gentoo.myrelib.util.DEFAULT_TELEOP_RESTORE_PHASES
import gentoo.myrelib.util.PoseRepository
import gentoo.myrelib.util.cleanupAll

/** Driver-controlled opmode with per-run gamepad bindings. */
@Teleop
abstract class Teleop(
    final override val alliance: Alliance,
) : RobotOpMode(alliance) {
    protected lateinit var inputs: FtcInputBindings
        private set

    protected abstract val startPose: Pair<Alliance, Pose>

    override fun initStartPre() {
        super.initStartPre()
        inputs = FtcInputBindings(gamepad1, gamepad2)
        driverBindings(inputs.driver)
        operatorBindings(inputs.operator)

        val (poseAlliance, pose) = startPose
        val startPose = if(poseAlliance == alliance) pose else pose.invert()
        val restoredPose = PoseRepository.restoreForTeleop(alliance, DEFAULT_TELEOP_RESTORE_PHASES)
        PoseRepository.endTracking()
        restoredPose?.apply { BaseRobot.INSTANCE.motion.setPose(this.pose) }
            ?: BaseRobot.INSTANCE.motion.setPose(startPose)
    }

    protected abstract fun driverBindings(gamepad: GamepadTriggers)

    protected abstract fun operatorBindings(gamepad: GamepadTriggers)

    override fun playStartPre() {
        super.playStartPre()
        PoseRepository.beginTeleopTracking(alliance)
        BaseRobot.INSTANCE.strictPose?.let { PoseRepository.record(it) }
    }

    override fun playTickPre() {
        inputs.poll()
        super.playTickPre()
    }

    override fun cleanup() {
        cleanupAll(
            { PoseRepository.completeTeleopTracking(BaseRobot.INSTANCE.strictPose) },
            { if(::inputs.isInitialized) inputs.clear() },
            { super.cleanup() }
        )
    }
}

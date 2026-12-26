package gentoo.myrelib.opmode

import gentoo.myrelib.opmode.annotation.Auton
import gentoo.myrelib.pathing.BakedAutonSequence
import gentoo.myrelib.robot.BaseRobot
import gentoo.myrelib.util.Alliance
import gentoo.myrelib.util.PoseRepository

@Auton
abstract class Auton(
    final override val alliance: Alliance,
    private val defineAuton: BakedAutonSequence.Factory.() -> BakedAutonSequence.Builder
) : RobotOpMode(alliance) {
    private lateinit var sequence: BakedAutonSequence

    override fun initStart() {
        PoseRepository.beginAutonTracking(alliance)
        sequence = defineAuton(BakedAutonSequence.Factory(alliance)).build()
        BaseRobot.INSTANCE.motion.setPose(sequence.startPose)
    }

    override fun playStart() {
        sequence.start()
    }

    override fun playStop() {
        PoseRepository.completeAutonTracking(BaseRobot.INSTANCE.strictPose)
    }
}
package gentoo.myrelib.component

import com.pedropathing.algorithm.Algorithm
import com.pedropathing.algorithm.Foresight
import com.pedropathing.algorithm.ForesightConfig
import com.pedropathing.api.Paths
import com.pedropathing.controllers.Controller
import com.pedropathing.drivetrain.DrivePowers
import com.pedropathing.drivetrain.Drivetrain
import com.pedropathing.follower.Follower
import com.pedropathing.localization.Localizer
import com.pedropathing.localization.MotionState
import com.pedropathing.math.Pose as PedroPose
import com.pedropathing.math.Vector2D
import com.pedropathing.math.Velocity
import com.pedropathing.paths.PathTracker
import gentoo.myrelib.math.HALF_FIELD_SIZE
import gentoo.myrelib.math.Pose
import gentoo.myrelib.math.toPose
import gentoo.myrelib.pathing.Linear
import gentoo.myrelib.pathing.Path
import gentoo.myrelib.pathing.at
import gentoo.myrelib.robot.LifecycleRobot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Test

class MotionControllerTest {
    @Before
    @After
    fun resetRobotState() {
        LifecycleRobot.reset()
    }

    private class TestLocalizer : Localizer {
        private var current = MotionState.zero()

        override fun setPose(pose: PedroPose) {
            current = current.withPose(pose)
        }

        fun setVelocity(velocity: Velocity) {
            current = MotionState.ofVelocity(current.pose(), velocity)
        }

        override fun state(): MotionState = current

        override fun update() = Unit

        override fun reset() {
            current = MotionState.zero()
        }
    }

    private class TestDrivetrain : Drivetrain {
        var powers = DrivePowers.zero()
        var stopCount = 0

        override fun drive(powers: DrivePowers, manual: Boolean) {
            this.powers = powers
        }

        override fun maxScaling(current: DrivePowers, delta: DrivePowers) = 1.0

        override fun stop() {
            stopCount++
            powers = DrivePowers.zero()
        }

        override fun stop(brake: Boolean) = stop()

        override fun debug(): MutableMap<String, Any> = mutableMapOf()

        override fun interpolateVelocity(xRadius: Double, yRadius: Double, theta: Double) = 1.0
    }

    private class TestAlgorithm : Algorithm {
        var rawT = 0.0
        var advanceOnNextUpdate = false
        var holdTarget: PedroPose? = null

        override fun calculatePath(
            drivetrain: Drivetrain,
            pathTracker: PathTracker,
            state: MotionState,
            deltaTime: Double
        ): DrivePowers {
            if(advanceOnNextUpdate) {
                pathTracker.advance()
                advanceOnNextUpdate = false
            }
            return DrivePowers.zero()
        }

        override fun calculateHold(
            drivetrain: Drivetrain,
            target: PedroPose,
            state: MotionState,
            useScaling: Boolean,
            deltaTime: Double
        ): DrivePowers {
            holdTarget = target
            return DrivePowers.zero()
        }

        override fun completion() = rawT

        override fun parametricCompletion() = rawT

        override fun closestPose(): PedroPose = PedroPose.zero()

        override fun closestTangent(): Vector2D = Vector2D.iHat()

        override fun closestNormal(): Vector2D = Vector2D.jHat()

        override fun curvature() = 0.0

        override fun remainingDistance() = 0.0

        override fun atParametricEnd() = false

        override fun reset() = Unit

        override fun isBusy() = true

        override fun debug(): MutableMap<String, Any> = mutableMapOf()
    }

    private data class Fixture(
        val controller: MotionController,
        val follower: Follower,
        val localizer: TestLocalizer,
        val drivetrain: TestDrivetrain,
        val algorithm: TestAlgorithm
    )

    private fun fixture(): Fixture {
        val localizer = TestLocalizer()
        val drivetrain = TestDrivetrain()
        val algorithm = TestAlgorithm()
        val follower = Follower(localizer, drivetrain, algorithm)
        LifecycleRobot.initializeWithFollower(follower)
        return Fixture(LifecycleRobot.motion, follower, localizer, drivetrain, algorithm)
    }

    @Test
    fun `setPose updates Pedro and the cached myrelib pose immediately`() {
        val fixture = fixture()
        val pose = Pose(12.0, -8.0, 30.0)

        fixture.controller.setPose(pose)

        assertEquals(pose, fixture.controller.pose)
        assertEquals(HALF_FIELD_SIZE + pose.x, fixture.localizer.pose().x(), 1e-9)
        assertEquals(HALF_FIELD_SIZE + pose.y, fixture.localizer.pose().y(), 1e-9)
        assertEquals(Math.toRadians(60.0), fixture.localizer.pose().heading(), 1e-9)
    }

    @Test
    fun `mirrored Foresight modifiers use the current follower and restore path and segment settings`() {
        var pathEvaluations = 0
        var segmentEvaluations = 0
        val route = Path(
            Linear(Pose(), Pose(10.0, 0.0)).modifiers {
                segmentEvaluations++
                maxVelocityConstraint at 10.0
            },
            Linear(Pose(10.0, 0.0), Pose(20.0, 0.0))
        ).modifiers {
            pathEvaluations++
            maxVelocityConstraint at 20.0
            pathSkip at false
        }.mirrored()

        val config = ForesightConfig {
            it.naturalForwardDeceleration.set(1.0)
            it.naturalStrafeDeceleration.set(1.0)
            it.maxVelocityConstraint.set(30.0)
            it.pathSkip.set(true)
            it.forwardTranslational.set(Controller.proportional(1.0))
            it.strafeTranslational.set(Controller.proportional(1.0))
            it.headingFeedback.set(Controller.proportional(1.0))
            it.headingStaticFF.set(Controller.proportional(0.0))
            it.brake.set(Controller.proportional(1.0))
            it.coast.set(Controller.proportional(1.0))
        }
        LifecycleRobot.initializeWithFollower(Follower(TestLocalizer(), TestDrivetrain(), Foresight(config)))
        val path = route.build()
        assertEquals(1, pathEvaluations)
        assertEquals(1, segmentEvaluations)
        assertEquals(30.0, config.maxVelocityConstraint.get(), 0.0)
        val tracker = PathTracker(path)
        assertEquals(10.0, config.maxVelocityConstraint.get(), 0.0)
        assertFalse(config.pathSkip.get())
        assertEquals(-180.0, tracker.current().get(0.5).toPose().theta, 1e-9)
        tracker.advance()
        assertEquals(20.0, config.maxVelocityConstraint.get(), 0.0)
        assertFalse(config.pathSkip.get())
        tracker.release()
        assertTrue(config.pathSkip.get())
        assertEquals(30.0, config.maxVelocityConstraint.get(), 0.0)

        val other = ForesightConfig { it.maxVelocityConstraint.set(15.0) }
        val mixed = Path(Linear(Pose(), Pose(1.0, 0.0))).modifiers {
            pathSkip at false
            other.maxVelocityConstraint at 5.0
        }
        val mixedTracker = PathTracker(mixed.build())
        assertFalse(config.pathSkip.get())
        assertEquals(5.0, other.maxVelocityConstraint.get(), 0.0)
        assertEquals(30.0, config.maxVelocityConstraint.get(), 0.0)
        mixedTracker.release()
        assertEquals(15.0, other.maxVelocityConstraint.get(), 0.0)
        assertTrue(config.pathSkip.get())

        LifecycleRobot.motion.follow(path)
        assertEquals(10.0, config.maxVelocityConstraint.get(), 0.0)
        LifecycleRobot.reset()
        assertEquals(1, pathEvaluations)
        assertEquals(1, segmentEvaluations)
        assertEquals(30.0, config.maxVelocityConstraint.get(), 0.0)
        assertTrue(config.pathSkip.get())
    }

    @Test
    fun `field centric drive holds the reset heading when the stick is centered`() {
        val drivetrain = TestDrivetrain()
        val config = ForesightConfig {
            it.naturalForwardDeceleration.set(1.0)
            it.naturalStrafeDeceleration.set(1.0)
            it.headingBrakeCoefficients.set(Vector2D.cartesian(0.0, 0.0))
            it.headingFeedback.set(Controller.proportional(1.0))
        }
        LifecycleRobot.initializeWithFollower(Follower(TestLocalizer(), drivetrain, Foresight(config)))
        val motion = LifecycleRobot.motion
        motion.setPose(Pose(0.0, 0.0, 0.0))
        motion.moveFieldCentric(0.0, 0.0, 0.0, 0.0)
        motion.tick()

        motion.setPose(Pose(0.0, 0.0, 90.0))
        motion.moveFieldCentric(0.0, 0.0, null, 0.0)
        motion.tick()

        assertEquals(0.0, drivetrain.powers.turn(), 1e-9)
    }

    @Test
    fun `manual drive converts semantic axes to Pedro powers`() {
        val fixture = fixture()

        fixture.controller.moveRobotCentric(0.4, -0.3, 0.2)
        fixture.controller.tick()

        assertEquals(0.4, fixture.drivetrain.powers.forward(), 1e-9)
        assertEquals(0.3, fixture.drivetrain.powers.strafe(), 1e-9)
        assertEquals(-0.2, fixture.drivetrain.powers.turn(), 1e-9)
    }

    @Test
    fun `field forward remains forward when robot and driver face field up`() {
        val fixture = fixture()
        fixture.controller.setPose(Pose(0.0, 0.0, 0.0))

        fixture.controller.moveFieldCentric(1.0, 0.0, 0.0, 0.0)
        fixture.controller.tick()

        assertEquals(1.0, fixture.drivetrain.powers.forward(), 1e-9)
        assertEquals(0.0, fixture.drivetrain.powers.strafe(), 1e-9)
    }

    @Test
    fun `field forward rotates relative to the configured driver heading`() {
        val fixture = fixture()
        fixture.controller.setPose(Pose(0.0, 0.0, 0.0))

        fixture.controller.moveFieldCentric(1.0, 0.0, 0.0, 90.0)
        fixture.controller.tick()

        assertEquals(0.0, fixture.drivetrain.powers.forward(), 1e-9)
        assertEquals(-1.0, fixture.drivetrain.powers.strafe(), 1e-9)
    }

    @Test
    fun `single curve pathT is Pedro's raw parametric completion`() {
        val fixture = fixture()
        val path = Paths.curve(
            PedroPose(0.0, 0.0),
            PedroPose(4.0, 10.0),
            PedroPose(10.0, 0.0)
        ).constant(0.0)
        fixture.algorithm.rawT = 0.25

        fixture.controller.follow(path)
        fixture.controller.tick()

        assertTrue(fixture.controller.following)
        assertEquals(0.25, fixture.controller.pathT, 1e-9)
    }

    @Test
    fun `compound pathT remains monotonic across Pedro path segments`() {
        val fixture = fixture()
        val first = Paths.line(PedroPose(0.0, 0.0), PedroPose(10.0, 0.0)).constant(0.0)
        val second = Paths.line(PedroPose(10.0, 0.0), PedroPose(40.0, 0.0)).constant(0.0)
        fixture.algorithm.rawT = 0.25
        fixture.algorithm.advanceOnNextUpdate = true

        fixture.controller.follow(Paths.path(first, second))
        fixture.controller.tick()

        assertEquals(1, fixture.follower.pathIndex())
        assertEquals(0.4375, fixture.controller.pathT, 1e-9)
    }

    @Test
    fun `callback progress uses Pedro distance at the compound parameter and never retreats`() {
        val fixture = fixture()
        val line = Paths.line(PedroPose(0.0, 0.0), PedroPose(30.0, 0.0))
        val spline = Paths.curve(
            PedroPose(30.0, 0.0), PedroPose(31.0, 0.0),
            PedroPose(32.0, 0.0), PedroPose(80.0, 0.0)
        )
        val path = Paths.path(line, spline).constant(0.0)
        fixture.controller.follow(path)
        fixture.algorithm.advanceOnNextUpdate = true
        fixture.algorithm.rawT = 0.37
        fixture.controller.tick()

        val compoundT = (30.0 + 50.0 * 0.37) / 80.0
        val progress = path.curve.pathCompletion(compoundT)
        assertEquals(compoundT, fixture.controller.pathT, 1e-9)
        assertEquals(progress, fixture.controller.pathProgress, 1e-9)

        fixture.algorithm.rawT = 0.2
        fixture.controller.tick()
        assertTrue(fixture.controller.pathT < compoundT)
        assertEquals(progress, fixture.controller.pathProgress, 1e-9)
    }

    @Test
    fun `pathT reaches one as soon as Pedro advances past the final segment`() {
        val fixture = fixture()
        val path = Paths.line(PedroPose(0.0, 0.0), PedroPose(10.0, 0.0)).constant(0.0)
        fixture.algorithm.rawT = 0.0
        fixture.algorithm.advanceOnNextUpdate = true

        fixture.controller.follow(path)
        fixture.controller.tick()

        assertTrue(fixture.controller.following)
        assertEquals(1.0, fixture.controller.pathT, 1e-9)
    }

    @Test
    fun `tick caches speed and turn rate from the same update in myrelib units`() {
        val fixture = fixture()
        // Pedro reports counter-clockwise radians; myrelib turns clockwise in degrees
        fixture.localizer.setVelocity(Velocity(3.0, 4.0, Math.toRadians(30.0)))

        assertEquals(0.0, fixture.controller.speed, 0.0)
        fixture.controller.tick()

        assertEquals(5.0, fixture.controller.speed, 1e-9)
        assertEquals(-30.0, fixture.controller.turnRate, 1e-9)
    }

    @Test
    fun `velocity is over the field and does not depend on the robot's heading`() {
        val fixture = fixture()
        for(heading in listOf(0.0, 90.0, -135.0)) {
            fixture.controller.setPose(Pose(0.0, 0.0, heading))
            fixture.localizer.setVelocity(Velocity(3.0, -4.0, 0.0))
            fixture.controller.tick()

            assertEquals(3.0, fixture.controller.velocity.x, 1e-9)
            assertEquals(-4.0, fixture.controller.velocity.y, 1e-9)
        }
    }

    @Test
    fun `hold delegates a converted pose to Pedro`() {
        val fixture = fixture()

        val target = Pose(3.0, 4.0, -90.0)

        fixture.controller.hold(target)
        fixture.controller.tick()

        assertEquals(HALF_FIELD_SIZE + target.x, fixture.algorithm.holdTarget!!.x(), 1e-9)
        assertEquals(HALF_FIELD_SIZE + target.y, fixture.algorithm.holdTarget!!.y(), 1e-9)
        assertEquals(Math.PI, fixture.algorithm.holdTarget!!.heading(), 1e-9)
    }

    @Test
    fun `stop leaves follow mode and release immediately stops the drivetrain`() {
        val fixture = fixture()
        val path = Paths.line(PedroPose(0.0, 0.0), PedroPose(1.0, 0.0)).constant(0.0)

        fixture.controller.follow(path)
        assertTrue(fixture.controller.following)
        fixture.controller.stop()
        assertFalse(fixture.controller.following)

        fixture.controller.moveRobotCentric(1.0, 0.0, 0.0)
        fixture.controller.tick()
        fixture.controller.release()

        assertEquals(1, fixture.drivetrain.stopCount)
        assertEquals(0.0, fixture.drivetrain.powers.forward(), 1e-9)
    }
}

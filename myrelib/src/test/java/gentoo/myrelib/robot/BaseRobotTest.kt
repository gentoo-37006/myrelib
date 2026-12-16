package gentoo.myrelib.robot

import com.google.gson.JsonParser
import com.pedropathing.follower.Follower
import gentoo.myrelib.hardware.testHardwareScope
import com.qualcomm.robotcore.hardware.DcMotorEx
import com.qualcomm.robotcore.hardware.HardwareMap
import gentoo.myrelib.action.Action
import gentoo.myrelib.action.actionType
import gentoo.myrelib.component.Component
import gentoo.myrelib.component.ComponentConfig
import gentoo.myrelib.network.RobotTelemetryBridge
import gentoo.myrelib.network.RecordingFiles
import gentoo.myrelib.hardware.HardwareAccess
import gentoo.myrelib.opmode.OpMode
import gentoo.myrelib.recording.MatchRecorder
import gentoo.myrelib.util.Alliance
import java.lang.reflect.Proxy
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import com.qualcomm.robotcore.eventloop.opmode.OpMode as FTCOpMode

internal class HardwarelessOpMode : FTCOpMode() {
    var description = "initial"
    override fun init() = Unit
    override fun loop() = Unit
}

internal open class LifecycleComponent : Component() {
    var ticks = 0
    var releases = 0
    var calibrationOffset = 0
    val measuredPosition = hardware.get<DcMotorEx>("turret")?.currentPosition ?: 0
    var releaseFailure: Throwable? = null

    override fun tick() { ticks++ }
    override fun release() {
        releases++
        releaseFailure?.let { throw it }
    }
}

internal class LastComponent : LifecycleComponent()

internal object LifecycleRobot : BaseRobot() {
    override val LENGTH = 16.0
    override val WIDTH = 16.0
    override val config = ComponentConfig.enableAll()
    override var followerFactory: FollowerFactory = { error("Hardwareless test must not construct a follower") }
        private set

    fun initializeWithFollower(follower: Follower) {
        val previous = followerFactory
        val hardware = testHardwareScope()
        followerFactory = { map ->
            assertSame(hardware.hardwareMap, map)
            follower
        }
        try {
            initializeRobot(hardware = hardware, config = object : ComponentConfig() {
                override fun componentBindings() = bind(LifecycleComponent::class to false, LastComponent::class to false)
            })
        } finally {
            followerFactory = previous
        }
    }

    var constructions = 0
        private set
    var constructionFailure: Throwable? = null
    var rollbackFailure: Throwable? = null
    val component by component {
        constructions++
        LifecycleComponent().apply { releaseFailure = rollbackFailure }
    }
    val last by component {
        constructionFailure?.let { throw it }
        LastComponent()
    }

    fun declareSecondComponent() {
        component(::LifecycleComponent)
    }

    var recordingSetups = 0
    var recordingValue = 0
    var stateReads = 0
    var lastRecorder: MatchRecorder? = null
    override fun configureRecording(recorder: MatchRecorder) {
        recordingSetups++
        lastRecorder = recorder
        recorder.addState("cached") {
            stateReads++
            recordingValue
        }
    }
    fun initializeRobot(
        alliance: Alliance? = null,
        hardware: HardwareAccess = HardwareAccess.empty(),
        config: ComponentConfig = this.config,
        opMode: FTCOpMode = HardwarelessOpMode(),
    ) = startOpMode(opMode, alliance, hardware, config)
}

internal object DuplicateRobot : BaseRobot() {
    override val LENGTH = 16.0
    override val WIDTH = 16.0
    override val config = ComponentConfig.enableAll()
    override val followerFactory: FollowerFactory = { error("unused") }
}

class BaseRobotTest {
    @get:Rule val temporary = TemporaryFolder()
    private val robot = LifecycleRobot
    private val noMotion = object : ComponentConfig() {
        override fun componentBindings() = bind(LifecycleRobot::motion to false)
    }

    @Before fun clearRobotState() { robot.reset() }
    @After fun resetRobotState() {
        robot.constructionFailure = null
        robot.rollbackFailure = null
        if(robot.isInited) {
            robot.component.releaseFailure = null
            robot.last.releaseFailure = null
        }
        robot.reset()
        robot.lastRecorder?.awaitClosed()
        robot.lastRecorder = null
    }

    @Test fun `half dimensions are derived after subclass initialization`() {
        assertEquals(8.0, robot.HALF_LENGTH, 0.0)
        assertEquals(8.0, robot.HALF_WIDTH, 0.0)
    }

    @Test fun `each FTC INIT constructs fresh components and reset releases them`() {
        val constructions = robot.constructions
        assertThrows(IllegalStateException::class.java) { robot.component }
        assertEquals(constructions, robot.constructions)

        val firstSession = robot.initializeRobot(config = ComponentConfig.disableAll())
        assertEquals(constructions + 1, robot.constructions)
        val first = robot.component
        val firstActions = robot.actions
        val firstMotion = robot.motion
        assertSame(firstSession.components, robot.components)
        assertSame(first, robot.components[LifecycleComponent::class])
        assertEquals(constructions + 1, robot.constructions)
        assertTrue(first.disabled)
        robot.reset()
        assertThrows(IllegalStateException::class.java) { robot.component }
        assertThrows(IllegalStateException::class.java) { firstSession.components }
        assertEquals(1, first.releases)

        robot.initializeRobot()
        assertNotSame(first, robot.component)
        assertNotSame(firstActions, robot.actions)
        assertNotSame(firstMotion, robot.motion)
        assertSame(robot.component, robot.session.components[LifecycleComponent::class])
        assertFalse(robot.component.disabled)
        assertEquals(constructions + 2, robot.constructions)
    }

    @Test fun `duplicate class declarations fail before any hardware is constructed`() {
        val constructions = robot.constructions
        assertThrows(IllegalStateException::class.java) { robot.declareSecondComponent() }
        assertEquals(constructions, robot.constructions)
        robot.initializeRobot()
        assertSame(robot.component, robot.components[LifecycleComponent::class])
    }

    @Test fun `a second robot object in the same class loader is rejected`() {
        assertSame(robot, BaseRobot.INSTANCE)
        val error = assertThrows(ExceptionInInitializerError::class.java) { DuplicateRobot.isInited }
        assertTrue(error.cause is IllegalStateException)
        assertSame(robot, BaseRobot.INSTANCE)
    }

    @Test fun `idle has no session or alliance`() {
        assertFalse(robot.isInited)
        assertEquals(State.IDLE, robot.state)
        assertThrows(IllegalStateException::class.java) { robot.session }
        assertThrows(IllegalStateException::class.java) { Alliance.pick("blue", "red") }
    }

    @Test fun `normal initialization with all components disabled keeps the viewer hardwareless`() {
        val opMode = HardwarelessOpMode()
        robot.initializeRobot(config = ComponentConfig.disableAll(), opMode = opMode)
        val snapshot = RobotTelemetryBridge.snapshot()
        assertTrue(snapshot.active)
        assertEquals(opMode.javaClass.simpleName, snapshot.opMode)
        assertEquals(robot.WIDTH, snapshot.robot!!.width, 0.0)
        assertNull(snapshot.pose)
        assertTrue(robot.component.disabled)
        assertTrue(robot.actions.disabled)
        assertNull(robot.alliance)
        robot.reset()
        assertFalse(RobotTelemetryBridge.snapshot().active)
    }

    @Test fun `disabled constructors cannot access the hardware map during property initialization`() {
        val hardware = HardwareAccess.from(object : HardwareMap(null, null) {
            override fun <T : Any?> get(classOrInterface: Class<out T>, deviceName: String): T =
                error("Disabled component queried $deviceName")
        })
        robot.initializeRobot(hardware = hardware, config = ComponentConfig.disableAll())
        assertTrue(robot.component.disabled)
        assertEquals(0, robot.component.measuredPosition)
        assertThrows(IllegalStateException::class.java) { LastComponent() }
    }

    @Test fun `new components read their own measurements and start with fresh logical state`() {
        var encoder = 165
        val motor = Proxy.newProxyInstance(DcMotorEx::class.java.classLoader, arrayOf(DcMotorEx::class.java)) { _, method, _ ->
            when(method.name) {
                "getCurrentPosition" -> encoder
                else -> error("Construction must only read position, got ${method.name}")
            }
        }
        val hardware = HardwareAccess.from(object : HardwareMap(null, null) {
            override fun <T : Any?> get(classOrInterface: Class<out T>, deviceName: String): T = classOrInterface.cast(motor)!!
        })
        robot.initializeRobot(Alliance.BLUE, hardware, noMotion)
        assertThrows(IllegalStateException::class.java) { LifecycleComponent() }
        val original = robot.component
        val autonSession = robot.session
        original.calibrationOffset = 100
        assertEquals(165, original.measuredPosition)

        robot.reset()
        encoder = 190
        robot.initializeRobot(Alliance.RED, hardware, noMotion)
        val fresh = robot.component
        assertNotSame(original, fresh)
        assertNotSame(autonSession, robot.session)
        assertEquals(State.IDLE, autonSession.state)
        assertEquals(190, fresh.measuredPosition)
        assertEquals(0, fresh.calibrationOffset)
    }

    @Test fun `each session snapshots configuration before creating components`() {
        var enabled = false
        val config = object : ComponentConfig() {
            override fun componentBindings() = bind(LifecycleRobot::component to enabled)
        }
        robot.initializeRobot(config = config)
        val component = robot.component
        enabled = true
        robot.components.tick()
        assertTrue(component.disabled)
        assertEquals(0, component.ticks)

        robot.initializeRobot(config = config)
        robot.components.tick()
        assertFalse(robot.component.disabled)
        assertEquals(1, robot.component.ticks)
    }

    @Test fun `start signals PLAY once and reset releases the components once`() {
        robot.initializeRobot()
        val component = robot.component
        robot.start()
        assertEquals(State.PLAY, robot.state)
        assertThrows(IllegalStateException::class.java) { robot.start() }
        robot.reset()
        robot.reset()
        assertEquals(1, component.releases)
        assertFalse(robot.isInited)
    }

    @Test fun `robot state follows the framework opmode phase until the session ends`() {
        val opMode = object : OpMode() {
            override fun initStart() {
                robot.initializeRobot(config = ComponentConfig.disableAll(), opMode = this)
            }

            override fun playStart() {
                assertEquals(State.PLAY, robot.state)
                robot.start()
            }

            override fun playStop() {
                assertEquals(State.PLAY, robot.state)
            }

            override fun cleanup() = robot.reset()
        }
        opMode.hardwareMap = object : HardwareMap(null, null) {
            override fun <T : Any?> getAll(type: Class<out T>): MutableList<T> = mutableListOf()
        }

        assertEquals(State.IDLE, robot.state)
        opMode.init()
        val session = robot.session
        assertEquals(State.INIT, robot.state)
        assertThrows(IllegalStateException::class.java) { robot.start() }
        opMode.start()
        assertEquals(State.PLAY, session.state)
        opMode.stop()
        assertEquals(State.IDLE, robot.state)
        assertEquals(State.IDLE, session.state)
    }

    @Test fun `reset cancels running queued and reentrant work before the next session`() {
        robot.initializeRobot()
        val resource = Any()
        var stopped = false
        var queuedBuilds = 0
        val queued by actionType {
            queuedBuilds++
            object : Action() {}.requiring(resource).withPriority(gentoo.myrelib.action.ActionPriority.LOW)
                .withBlockedBehavior(gentoo.myrelib.action.BlockedBehavior.QUEUE)
        }
        val running by actionType {
            object : Action() {
                override fun canContinue() = true
                override fun stop(interrupted: Boolean) { stopped = interrupted; queued.submit() }
            }.requiring(resource)
        }
        running.submit()
        queued.submit()
        assertTrue(queued.isStaged())
        robot.reset()
        assertTrue(stopped)
        assertEquals(1, queuedBuilds)
        robot.initializeRobot()
        assertTrue(robot.runningActions.isEmpty())
        assertFalse(queued.isStaged())
    }

    @Test fun `an action factory ending its session cannot submit its result into the next one`() {
        robot.initializeRobot()
        var starts = 0
        val stale by actionType {
            robot.reset()
            robot.initializeRobot()
            object : Action() {
                override fun start() { starts++ }
            }
        }
        stale.submit()
        assertEquals(0, starts)
        assertTrue(robot.runningActions.isEmpty())
    }

    @Test fun `an override stop callback ending its session cannot restart incoming work`() {
        robot.initializeRobot()
        val resource = Any()
        var starts = 0
        val old by actionType { object : Action() {
            override fun stop(interrupted: Boolean) {
                robot.reset()
                robot.initializeRobot()
            }
        }.requiring(resource) }
        val incoming by actionType { object : Action() {
            override fun start() { starts++ }
        }.requiring(resource).withPriority(gentoo.myrelib.action.ActionPriority.HIGH) }
        old.submit()
        incoming.submit()
        assertEquals(0, starts)
        assertTrue(robot.runningActions.isEmpty())
    }

    @Test fun `failed construction releases already created components and permits another session`() {
        val constructionFailure = IllegalStateException("construction failed")
        val cleanupFailure = IllegalArgumentException("release failed")
        robot.constructionFailure = constructionFailure
        robot.rollbackFailure = cleanupFailure

        val failure = assertThrows(IllegalStateException::class.java) { robot.initializeRobot(Alliance.BLUE) }
        assertSame(constructionFailure, failure)
        assertThrows(IllegalStateException::class.java) { LifecycleComponent() }
        assertEquals(listOf(cleanupFailure), failure.suppressed.toList())
        assertFalse(robot.isInited)
        assertFalse(RobotTelemetryBridge.snapshot().active)
        assertThrows(IllegalStateException::class.java) { robot.alliance }

        robot.constructionFailure = null
        robot.rollbackFailure = null
        robot.initializeRobot()
        assertTrue(robot.isInited)
    }

    @Test fun `reset attempts all cleanup and preserves action and component failures`() {
        robot.initializeRobot()
        val first = IllegalStateException("action failed")
        val second = IllegalArgumentException("component failed")
        val third = AssertionError("last failed")
        val last = robot.last
        robot.component.releaseFailure = second
        last.releaseFailure = third
        val failing by actionType { object : Action() {
            override fun stop(interrupted: Boolean) { throw first }
        } }
        failing.submit()
        val thrown = assertThrows(IllegalStateException::class.java) { robot.reset() }
        assertSame(first, thrown)
        assertEquals(listOf(second, third), thrown.suppressed.toList())
        assertEquals(1, last.releases)
        assertFalse(robot.isInited)
        assertFalse(RobotTelemetryBridge.snapshot().active)
        robot.reset()
    }

    @Test fun `initialization and component loops do not implicitly start recording`() {
        RecordingFiles.attach(temporary.root)
        for(config in listOf(ComponentConfig.enableAll(), ComponentConfig.disableAll())) {
            robot.recordingValue = 42
            robot.initializeRobot(config = config)
            robot.components.tick()
            assertEquals(42, RobotTelemetryBridge.snapshot().states["cached"])
            robot.recordState(force = true)
            robot.start()
            robot.components.tick()
            robot.recordState(force = true)
            robot.reset()
        }
        assertTrue(RecordingFiles.list().isEmpty())
    }

    @Test fun `opmodes explicitly start and sample recording during INIT or PLAY`() {
        RecordingFiles.attach(temporary.root)
        val files = mutableSetOf<java.io.File>()
        for((index, config) in listOf(ComponentConfig.enableAll(), ComponentConfig.disableAll()).withIndex()) {
            val setups = robot.recordingSetups
            val opMode = HardwarelessOpMode()
            robot.initializeRobot(Alliance.RED, config = config, opMode = opMode)
            if(index == 1) robot.start()
            robot.recordingValue = index + 10
            robot.startRecording()
            robot.startRecording() // A duplicate call must not create another writer or reconfigure states.
            assertEquals(setups + 1, robot.recordingSetups)
            robot.components.tick() // Live polling alone must not append to disk.
            val reads = robot.stateReads
            robot.recordState(force = true)
            assertEquals(reads + 1, robot.stateReads)
            val live = JsonParser().parse(RobotTelemetryBridge.json()).asJsonObject
            robot.reset()
            robot.lastRecorder!!.awaitClosed()
            val file = (RecordingFiles.list().toSet() - files).single()
            files += file
            val events = file.readLines().map { JsonParser().parse(it).asJsonObject }
            val header = events.first()
            assertEquals(opMode.javaClass.simpleName, header["opMode"].asString)
            assertEquals("RED", header["alliance"].asString)
            assertTrue(header["states"].asJsonArray.any { it.asString == "motionPath" })
            val sample = events.single { it["type"].asString == "sample" }
            assertEquals(index + 10, sample["states"].asJsonObject["cached"].asInt)
            assertEquals(live["states"], sample["states"])
            assertEquals(live["errors"], sample["errors"])
            assertEquals(live["phase"], sample["phase"])
            assertEquals(if(index == 0) "INIT" else "PLAY", sample["phase"].asString)
            assertEquals("end", events.last()["type"].asString)

            // Starting a subsequent session must not resume recording without another explicit call.
            robot.initializeRobot()
            robot.recordState(force = true)
            robot.reset()
            assertEquals(files, RecordingFiles.list().toSet())
        }
    }

    @Test fun `recording phases follow lifecycle transitions within the same session`() {
        RecordingFiles.attach(temporary.root)
        robot.initializeRobot(config = ComponentConfig.disableAll())
        robot.startRecording()
        robot.recordState(force = true)
        robot.start()
        robot.recordState(force = true)
        robot.reset()
        robot.recordState(force = true) // No recorder remains after reset.
        robot.lastRecorder!!.awaitClosed()

        val phases = RecordingFiles.list().single().readLines()
            .map { JsonParser().parse(it).asJsonObject }
            .filter { it["type"].asString == "sample" }
            .map { it["phase"].asString }
        assertEquals(listOf(State.INIT.name, State.PLAY.name), phases)
    }

    @Test fun `recording hooks require an active session and run on the opmode thread`() {
        assertThrows(IllegalStateException::class.java) { robot.startRecording() }
        RecordingFiles.attach(temporary.root)
        robot.initializeRobot(config = ComponentConfig.disableAll())
        robot.startRecording()
        val errors = java.util.concurrent.atomic.AtomicInteger()
        Thread {
            for(call in listOf({ robot.startRecording() }, { robot.recordState(force = true) })) {
                try { call() }
                catch(expected: IllegalStateException) { errors.incrementAndGet() }
            }
        }.apply { start(); join() }
        assertEquals(2, errors.get())
        robot.recordState(force = true)
        robot.reset()
        robot.lastRecorder!!.awaitClosed()
        assertEquals(1, RecordingFiles.list().single().readLines().count {
            JsonParser().parse(it).asJsonObject["type"].asString == "sample"
        })
    }

    @Test fun `each session owns its current opmode and exposes live opmode data`() {
        val firstOpMode = HardwarelessOpMode()
        robot.initializeRobot(opMode = firstOpMode)
        val firstSession = robot.session
        assertSame(firstOpMode, firstSession.opMode)
        robot.start()
        firstOpMode.description = "running"
        assertEquals("running", (robot.session.opMode as HardwarelessOpMode).description)

        robot.reset()
        assertThrows(IllegalStateException::class.java) { robot.session }
        val nextOpMode = HardwarelessOpMode()
        robot.initializeRobot(opMode = nextOpMode)
        assertNotSame(firstSession, robot.session)
        assertSame(nextOpMode, robot.session.opMode)
        assertEquals("initial", (robot.session.opMode as HardwarelessOpMode).description)
        assertEquals(State.IDLE, firstSession.state)
    }

    @Test fun `session alliance is replaced at boundaries without changing the robot`() {
        robot.initializeRobot(Alliance.RED)
        assertEquals("red", Alliance.pick("blue", "red"))
        robot.reset()
        assertThrows(IllegalStateException::class.java) { robot.alliance }
        robot.initializeRobot(Alliance.BLUE)
        assertEquals("blue", Alliance.pick("blue", "red"))
    }
}

package gentoo.myrelib.robot

import com.pedropathing.follower.Follower
import com.qualcomm.robotcore.hardware.HardwareMap
import com.qualcomm.robotcore.util.RobotLog
import gentoo.myrelib.action.ActionInstance
import gentoo.myrelib.action.ActionType
import gentoo.myrelib.component.*
import gentoo.myrelib.hardware.HardwareAccess
import gentoo.myrelib.math.Pose
import gentoo.myrelib.network.FieldPath
import gentoo.myrelib.network.RecordingFiles
import gentoo.myrelib.network.RobotTelemetryBridge
import gentoo.myrelib.opmode.OpMode
import gentoo.myrelib.recording.MatchRecorder
import gentoo.myrelib.recording.RecordingConfig
import gentoo.myrelib.util.Alliance
import gentoo.myrelib.util.PoseRepository
import gentoo.myrelib.util.cleanupAll
import kotlin.properties.ReadOnlyProperty
import kotlin.reflect.KProperty
import com.pedropathing.paths.Path as PedroPath
import com.qualcomm.robotcore.eventloop.opmode.OpMode as FTCOpMode

typealias FollowerFactory = (HardwareMap) -> Follower
typealias RobotFactory<T> = (Context) -> T

/** Inputs used to construct one opmode's robot instance. */
class Context internal constructor(
    val hardware: HardwareAccess,
    val config: ComponentConfig,
    val followerFactory: FollowerFactory,
    val alliance: Alliance?,
    internal val components: ComponentRegistry,
)

/** Owns all components constructed for one opmode. */
open class BaseRobotInstance(context: Context) {
    private val hardware = context.hardware
    private val config = context.config.instance()
    val alliance = context.alliance
    val components = context.components
    val actions by component(::ActionController)
    val motion by component { hardware, disabled ->
        MotionController(hardware, context.followerFactory, disabled)
    }

    protected fun <T : Component> component(factory: (HardwareAccess, Boolean) -> T) =
        ComponentDelegate { name ->
            val disabled = config.isDisabled(name)
            components.register(name, factory(hardware.forComponent(disabled), disabled))
        }

    class ComponentDelegate<T : Component> internal constructor(private val register: (String) -> T) {
        operator fun provideDelegate(thisRef: BaseRobotInstance, property: KProperty<*>): ReadOnlyProperty<BaseRobotInstance, T> {
            val component = register(property.name)
            return ReadOnlyProperty { _, _ -> component }
        }
    }
}

enum class State { IDLE, INIT, PLAY }

/** One opmode execution and its FTC context. */
class RobotSession internal constructor(
    val opMode: FTCOpMode,
    val alliance: Alliance?,
) {
    val opModeName: String get() = opMode.javaClass.simpleName

    private var started = false
    private var ended = false
    private val frameworkOpMode = opMode as? OpMode

    val state: State
        get() {
            if(ended) return State.IDLE
            return when(frameworkOpMode?.phase) {
                OpMode.Phase.INIT -> State.INIT
                OpMode.Phase.PLAY -> State.PLAY
                // Bare FTC iterative opmodes signal PLAY by calling BaseRobot.start().
                null -> if(started) State.PLAY else State.INIT
            }
        }

    internal val owner = Thread.currentThread()

    internal fun checkThread() {
        check(owner === Thread.currentThread()) { "Robot lifecycle must run on the opmode thread" }
    }

    internal fun markStarted() {
        checkThread()
        check(!started) { "Session has already started" }
        check(frameworkOpMode?.phase != OpMode.Phase.INIT) { "The opmode has not entered PLAY" }
        started = true
    }

    internal fun end() {
        ended = true
    }
}

/** Process-wide robot singleton that creates a fresh robot instance at each FTC INIT. */
abstract class BaseRobot<T : BaseRobotInstance> {
    companion object {
        val INSTANCE: BaseRobot<*>
            get() = singleton
                ?: throw IllegalStateException("Robot singleton not present")

        private var singleton: BaseRobot<*>? = null
    }

    private var currentInstance: T? = null
    private var telemetry: MatchRecorder? = null
    private var currentSession: RobotSession? = null
    private var resetting = false
    private var initializing = false
    private var startingRecording = false
    protected val instance: T get() = currentInstance ?: error("Robot has no active instance")
    val components: ComponentRegistry get() = instance.components
    val actions: ActionController get() = instance.actions
    val motion: MotionController get() = instance.motion

    val session: RobotSession
        get() = currentSession ?: error("Robot has no active opmode session")
    val state: State get() = currentSession?.state ?: State.IDLE

    val isInited: Boolean get() = currentInstance != null

    val alliance: Alliance? get() = session.alliance

    val runningActions: Map<ActionType, ActionInstance> get() = actions.runningActions

    fun follow(path: PedroPath) = motion.follow(path)

    val following: Boolean get() = motion.following

    val pathT: Double get() = motion.pathT

    /**
     * Current follower estimate, cached by the follower exactly once per component tick.
     * Once the robot is initialized this always returns a pose, substituting the
     * field origin when the follower is disabled or has not localized yet. It
     * throws while no robot instance is active. Use [strictPose] where the
     * origin would be a wrong answer rather than a harmless default.
     */
    val pose: Pose
        get() = motion.pose ?: Pose()

    /**
     * Current follower estimate, cached by the follower exactly once per component tick.
     * Null while idle or until the current instance has established a pose.
     */
    val strictPose: Pose?
        get() = currentInstance?.motion?.pose

    abstract val config: ComponentConfig
    abstract val followerFactory: FollowerFactory
    abstract val robotFactory: RobotFactory<T>

    protected open val recordingConfig = RecordingConfig()

    /** Registers cached states for the live feed and optional recording at each opmode INIT. */
    protected open fun configureRecording(recorder: MatchRecorder) {}

    /** Publishes current state and appends it to an active recording when due. */
    fun recordState(force: Boolean = false) = publishState(record = true, force = force)

    private fun publishState(record: Boolean, force: Boolean) {
        val sender = telemetry ?: return
        val active = session
        active.checkThread()
        sender.emit(active.state.name, force, record) { sample, now ->
            if(currentSession === active) RobotTelemetryBridge.publish(
                sample,
                motion.activePath,
                now
            )
        }
    }

    internal fun recordPath(path: FieldPath) {
        telemetry?.recordPath(path)
    }

    /** Opt in for this session from an opmode hook. Repeated calls keep the same recording. */
    fun startRecording() {
        val active = session
        active.checkThread()
        check(!initializing && !resetting && !startingRecording) { "Start recording from an opmode hook" }
        val sender = checkNotNull(telemetry)
        if(sender.hasStarted || !recordingConfig.enabled) return
        val file = RecordingFiles.newFile() ?: return
        startingRecording = true
        try {
            sender.start(file, active.opModeName, active.alliance?.name, WIDTH, LENGTH)
            motion.activePath?.let(sender::recordPath)
        }
        catch(error: Exception) {
            RobotLog.ee("MatchRecorder", error, "Could not start match recording")
        }
        finally {
            startingRecording = false
        }
    }

    /** inches */
    abstract val LENGTH: Double
    val HALF_LENGTH: Double get() = LENGTH / 2

    /** inches */
    abstract val WIDTH: Double
    val HALF_WIDTH: Double get() = WIDTH / 2

    init {
        val existing = singleton
        // make sure only sloth reload can create a new robot singleton
        check(existing == null || existing.javaClass.classLoader !== javaClass.classLoader) {
            "The robot singleton has already been created"
        }
        singleton = this
    }

    /** Creates the robot instance and components for this FTC INIT. */
    fun startOpMode(
        opMode: FTCOpMode,
        alliance: Alliance? = null,
        config: ComponentConfig = this.config,
    ): RobotSession {
        check(!resetting && !initializing && !startingRecording) { "Cannot start an opmode session from a lifecycle callback" }
        reset()
        val hardwareMap = opMode.hardwareMap
        PoseRepository.attach(hardwareMap.appContext)
        RecordingFiles.attach(hardwareMap.appContext.filesDir)
        return startOpMode(
            opMode,
            alliance,
            HardwareAccess.from(hardwareMap),
            config,
            followerFactory,
        )
    }

    /** Specialized initialization seam, also usable with hardwareless sources on the JVM. */
    protected fun startOpMode(
        opMode: FTCOpMode,
        alliance: Alliance? = null,
        hardware: HardwareAccess = HardwareAccess.empty(),
        config: ComponentConfig = this.config,
        followerFactory: FollowerFactory = this.followerFactory,
    ): RobotSession {
        check(!resetting && !initializing && !startingRecording) { "Cannot start an opmode session from a lifecycle callback" }
        reset()
        return initialize(
            hardware,
            config,
            followerFactory,
            RobotSession(opMode, alliance)
        )
    }

    private fun initialize(
        hardware: HardwareAccess,
        config: ComponentConfig,
        followerFactory: FollowerFactory,
        newSession: RobotSession,
    ): RobotSession {
        val registry = ComponentRegistry(newSession.owner) { publishState(record = false, force = false) }
        initializing = true
        currentSession = newSession
        try {
            RobotTelemetryBridge.begin(newSession.opModeName, WIDTH, LENGTH)
            currentInstance = robotFactory(Context(hardware, config, followerFactory, newSession.alliance, registry)).also {
                check(it.components === registry) { "The robot factory must use the current opmode's context" }
            }
            val sender = MatchRecorder(recordingConfig)
            telemetry = sender
            configureRecording(sender)
            sender.addDefaultPose { motion.pose.takeUnless { motion.disabled } }
            sender.addState("motionPath") {
                motion.activePath?.let { mapOf("id" to it.id, "t" to motion.pathT) }
            }
            return newSession
        }
        catch(failure: Throwable) {
            initializing = false
            try {
                // The factory can fail after registering components but before returning an instance.
                reset(registry)
            }
            catch(cleanupFailure: Throwable) {
                if(failure !== cleanupFailure) failure.addSuppressed(cleanupFailure)
            }
            throw failure
        }
        finally {
            initializing = false
        }
    }

    /** Marks the session started. For bare FTC opmodes, this signals PLAY. */
    fun start() {
        session.markStarted()
    }

    fun removeAllActions() = actions.removeAll()

    internal fun reset(session: RobotSession) {
        if(currentSession === session) reset()
    }

    /** Ends execution, releases components, and discards the opmode's robot instance. */
    fun reset() = reset(currentInstance?.components)

    private fun reset(registry: ComponentRegistry?) {
        check(!initializing && !startingRecording) { "Cannot reset a session from an initialization or recording callback" }
        if(resetting) return
        currentSession?.checkThread()
        resetting = true
        val active = currentSession
        try {
            cleanupAll(
                { registry?.release() },
                { telemetry?.stop() },
                { RobotTelemetryBridge.stop() },
            )
        }
        finally {
            telemetry = null
            currentInstance = null
            active?.end()
            currentSession = null
            resetting = false
        }
    }
}

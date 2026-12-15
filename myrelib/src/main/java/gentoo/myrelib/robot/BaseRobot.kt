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
import kotlin.reflect.KClass
import com.pedropathing.paths.Path as PedroPath
import com.qualcomm.robotcore.eventloop.opmode.OpMode as FTCOpMode

typealias FollowerFactory = (HardwareMap) -> Follower
private typealias ComponentFactory<T> = (HardwareAccess, FollowerFactory, Boolean) -> T

enum class State { IDLE, INIT, PLAY }

/** One opmode execution, its FTC context, and its components. */
class RobotSession internal constructor(
    val opMode: FTCOpMode,
    val alliance: Alliance?,
) {
    val opModeName: String get() = opMode.javaClass.simpleName
    internal var registry: ComponentRegistry? = null
    val components: ComponentRegistry
        get() = registry ?: error("Components are only available after construction and before reset")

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
        registry = null
        ended = true
    }
}

/** The singleton declares factories. Each FTC INIT creates a fresh set of components. */
abstract class BaseRobot {
    companion object {
        val INSTANCE: BaseRobot
            get() = singleton
                ?: throw IllegalStateException("Robot singleton not present")

        private var singleton: BaseRobot? = null
    }

    private val definitions = linkedMapOf<KClass<out Component>, ComponentFactory<Component>>()
    private var telemetry: MatchRecorder? = null
    private var currentSession: RobotSession? = null
    private var resetting = false
    private var initializing = false
    private var startingRecording = false
    val components: ComponentRegistry get() = session.components
    val actions by component(::ActionController)
    val motion by declareComponent(MotionController::class, ::MotionController)

    /** Register a constructor at declaration time and run it once per FTC INIT. */
    protected inline fun <reified T : Component> component(noinline factory: () -> T) =
        declareComponent(T::class) { hardware, _, disabled -> Component.construct(hardware, disabled, factory) }

    /** Also accept components that explicitly declare their hardware and disabled parameters. */
    protected inline fun <reified T : Component> component(
        noinline factory: (HardwareAccess, Boolean) -> T
    ) = declareComponent(T::class) { hardware, _, disabled -> factory(hardware, disabled) }

    @PublishedApi
    internal fun <T : Component> declareComponent(
        type: KClass<T>,
        factory: ComponentFactory<T>
    ): ReadOnlyProperty<BaseRobot, T> {
        check(type !in definitions) { "Component ${type.java.name} is already declared" }
        definitions[type] = factory
        return ReadOnlyProperty { robot, _ -> robot.components[type] }
    }

    val session: RobotSession
        get() = currentSession ?: error("Robot has no active opmode session")
    val state: State get() = currentSession?.state ?: State.IDLE

    val isInited: Boolean get() = currentSession?.registry != null

    val alliance: Alliance? get() = session.alliance

    val runningActions: Map<ActionType, ActionInstance> get() = actions.runningActions

    fun follow(path: PedroPath) = motion.follow(path)

    val following: Boolean get() = motion.following

    val pathT: Double get() = motion.pathT

    /**
     * Current follower estimate, cached by the follower exactly once per component tick.
     * Once the robot is initialized this always returns a pose, substituting the
     * field origin when the follower is disabled or has not localized yet. It
     * throws while no session is active. Use [strictPose] where the
     * origin would be a wrong answer rather than a harmless default.
     */
    val pose: Pose
        get() = motion.pose ?: Pose()

    /**
     * Current follower estimate, cached by the follower exactly once per component tick.
     * Null while idle or until the current session has established a pose.
     */
    val strictPose: Pose?
        get() = if(isInited) motion.pose else null

    abstract val config: ComponentConfig
    abstract val followerFactory: FollowerFactory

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

    /** Creates the session and its components for this FTC INIT. */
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
            val snapshot = config.instance()
            for((type, factory) in definitions) {
                val disabled = snapshot.isDisabled(type)
                val component = factory(hardware.forComponent(disabled), followerFactory, disabled)
                registry.register(component)
                check(component::class == type) {
                    "Declare ${component.javaClass.name} using its concrete type instead of ${type.java.name}"
                }
            }
            newSession.registry = registry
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
                // A constructor may fail before the registry is available through the session.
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

    /** Releases the current opmode's components and ends its session. */
    fun reset() = reset(currentSession?.registry)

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
            active?.end()
            currentSession = null
            resetting = false
        }
    }
}

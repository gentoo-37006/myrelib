package gentoo.myrelib.pathing

import com.pedropathing.api.Paths
import gentoo.myrelib.action.ActionSubmission
import gentoo.myrelib.action.ActionType
import com.pedropathing.paths.Path as PedroPath

class Path(vararg segments: Segment) {
    private val segments = segments.toList()
    private var heading: Heading = ConstantHeading()
    private var pathActions: MutableList<Pair<Double, ActionCallback>> = mutableListOf()
    private val modifiers = mutableListOf<ForesightBlock>()

    init {
        require(this.segments.isNotEmpty()) {
            "a Path needs at least 1 segment"
        }
    }

    val startPose get() = segments[0].start

    fun constantHeading(heading: Double): Path {
        this.heading = ConstantHeading(heading)
        return this
    }

    fun tangentHeading(): Path {
        this.heading = TangentHeading()
        return this
    }

    fun reversedTangentHeading(): Path {
        this.heading = TangentHeading(true)
        return this
    }

    fun linearHeading(startHeading: Double, endHeading: Double): Path {
        this.heading = LinearHeading(startHeading, endHeading)
        return this
    }

    fun linearHeading(
        startHeading: Double,
        endHeading: Double,
        start: Double,
        end: Double
    ): Path {
        this.heading = LinearHeading(startHeading, endHeading, start, end)
        return this
    }

    /** Submits [action] at [progress], the distance fraction of the entire path. */
    fun submitAt(progress: Double, action: ActionType): Path = submitAt(progress, action())

    /** Submits [action] at [progress], the distance fraction of the entire path. */
    fun submitAt(progress: Double, action: ActionSubmission): Path {
        require(progress in 0.0..1.0) { "callback progress must be in [0, 1], got $progress" }
        pathActions.add(progress to ActionCallback(action.type, start = true, submission = action))
        return this
    }

    /** Removes [action] at [progress], the distance fraction of the entire path. */
    fun removeAt(progress: Double, action: ActionType): Path {
        require(progress in 0.0..1.0) { "callback progress must be in [0, 1], got $progress" }
        pathActions.add(progress to ActionCallback(action, start = false))
        return this
    }

    /** Collect temporary settings for the active Pedro Foresight follower. */
    fun modifiers(block: ForesightBlock) = apply { modifiers.add(block) }

    fun mirrored(): Path {
        val newPath = Path(*segments.map { it.mirrored() }.toTypedArray())
        newPath.heading = heading.mirrored()
        newPath.modifiers.addAll(modifiers)
        newPath.pathActions = pathActions.toMutableList()
        return newPath
    }

    fun build(): PedroPath {
        val pathModifiers = modifiers.collectModifiers()
        val paths = segments.map { it.build(pathModifiers) }.toTypedArray()
        val path = paths.singleOrNull() ?: Paths.path(*paths)
        return path.heading(heading.asPedro())
    }

    internal fun callbacks(): List<Pair<Double, () -> Unit>> =
        pathActions.sortedBy { it.first }.map { (progress, callback) -> progress to callback::run }

    /** Held as data so mirrored paths can copy callbacks without sharing run state. */
    private class ActionCallback(
        val action: ActionType,
        val start: Boolean,
        val submission: ActionSubmission? = null,
    ) {
        fun run() = if(start) submission!!.submit() else action.remove()
    }
}

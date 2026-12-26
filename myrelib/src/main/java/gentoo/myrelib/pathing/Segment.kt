package gentoo.myrelib.pathing

import com.pedropathing.config.Modifier
import gentoo.myrelib.math.Pose
import com.pedropathing.paths.Path as PedroPath

/** A single line or spline within a path. */
sealed class Segment {
    abstract val start: Pose
    abstract val end: Pose
    private val modifiers = mutableListOf<Modifier>()

    fun modifiers(vararg modifiers: Modifier) = apply { this.modifiers.addAll(modifiers) }

    abstract fun mirrored(): Segment

    protected fun <T : Segment> mirrorOptionsTo(target: T): T {
        target.modifiers.addAll(modifiers)
        return target
    }

    protected abstract fun toPedro(): PedroPath

    internal fun build(): PedroPath = toPedro().with(modifiers)
}

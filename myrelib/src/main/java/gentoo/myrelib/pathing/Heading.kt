package gentoo.myrelib.pathing

import com.pedropathing.paths.interpolator.Interpolator
import com.pedropathing.utils.Angle
import gentoo.myrelib.math.invert
import gentoo.myrelib.math.toPedro

sealed class Heading {
    abstract fun asPedro(): Interpolator

    abstract fun mirrored(): Heading
}

class ConstantHeading(val heading: Double = 0.0) : Heading() {
    override fun asPedro(): Interpolator = Interpolator.constant(heading.toPedro())

    override fun mirrored() = ConstantHeading(heading.invert())
}

class LinearHeading(
    val startHeading: Double,
    val endHeading: Double,
    val start: Double,
    val end: Double
) : Heading() {
    constructor(startHeading: Double, endHeading: Double) : this(
        startHeading,
        endHeading,
        0.0,
        1.0
    )

    init {
        if(start !in 0.0..<end) {
            throw IllegalArgumentException("start % must be in [0, $end), got $start")
        }
        if(end <= start || end > 1.0) {
            throw IllegalArgumentException("end % must be in ($start, 1], got $end")
        }
    }

    override fun asPedro(): Interpolator {
        val start = startHeading.toPedro()
        val delta = Angle.error(start, endHeading.toPedro())
        return Interpolator { _, t ->
            val progress =
                ((t - this@LinearHeading.start) / (end - this@LinearHeading.start)).coerceIn(
                    0.0,
                    1.0
                )
            Angle.normalize(start + delta * progress)
        }
    }

    override fun mirrored() = LinearHeading(
        startHeading.invert(),
        endHeading.invert(),
        start,
        end
    )
}

class TangentHeading(
    val reversed: Boolean = false
) : Heading() {
    override fun asPedro(): Interpolator = if(reversed) {
        Interpolator.tangent.reverse()
    }
    else {
        Interpolator.tangent
    }

    override fun mirrored() = this
}

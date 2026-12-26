package gentoo.myrelib.pathing

import com.pedropathing.api.Paths
import com.pedropathing.paths.Path
import gentoo.myrelib.math.Pose
import gentoo.myrelib.math.toPedro

class Spline(
    override val start: Pose,
    val control1: Pose,
    val control2: Pose,
    override val end: Pose
) : Segment() {
    override fun mirrored() =
        mirrorOptionsTo(Spline(start.invert(), control1.invert(), control2.invert(), end.invert()))

    override fun toPedro(): Path =
        Paths.curve(start.toPedro(), control1.toPedro(), control2.toPedro(), end.toPedro())
}

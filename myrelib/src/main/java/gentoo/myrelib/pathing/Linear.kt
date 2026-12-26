package gentoo.myrelib.pathing

import com.pedropathing.api.Paths
import com.pedropathing.paths.Path
import gentoo.myrelib.math.Pose
import gentoo.myrelib.math.toPedro

class Linear(
    override val start: Pose,
    override val end: Pose
) : Segment() {
    override fun mirrored() = mirrorOptionsTo(Linear(start.invert(), end.invert()))

    override fun toPedro(): Path = Paths.line(start.toPedro(), end.toPedro())
}

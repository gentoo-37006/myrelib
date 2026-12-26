package gentoo.myrelib.pathing

import com.pedropathing.algorithm.ForesightConfig
import com.pedropathing.config.ConfigVar
import com.pedropathing.config.Modifier
import gentoo.myrelib.robot.BaseRobot

typealias ForesightBlock = context(ForesightModifiers) ForesightConfig.() -> Unit

/** Collect temporary settings before Pedro applies them. */
class ForesightModifiers internal constructor() {
    internal val settings = mutableListOf<Modifier>()
}

context(collector: ForesightModifiers)
infix fun <T> ConfigVar<T>.at(value: T) {
    collector.settings.add(this.at(value))
}

internal fun List<ForesightBlock>.collectModifiers(): List<Modifier> {
    if(isEmpty()) return emptyList()
    val motion = BaseRobot.INSTANCE.motion
    if(motion.disabled) return emptyList()
    val config = checkNotNull(motion.foresightConfig) {
        "Foresight modifiers require a follower using Foresight"
    }
    val collector = ForesightModifiers()
    forEach { it(collector, config) }
    return collector.settings
}

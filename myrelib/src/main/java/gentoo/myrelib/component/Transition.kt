package gentoo.myrelib.component

import java.util.*

/** A state change that can start from any of its source states. */
class Transition<State : Enum<State>> private constructor(
    sources: List<State>,
    val destination: State
) {
    val sources: List<State> = Collections.unmodifiableList(sources.toList())

    init {
        require(this.sources.isNotEmpty()) { "A transition needs at least one source" }
    }

    internal fun matches(state: State): Boolean = state in sources

    companion object {
        fun <State : Enum<State>> from(vararg states: State): Sources<State> =
            Sources(states.toList()) {}
    }

    /** Shared DSL for defining transitions from one or more source states. */
    open class Builder<State : Enum<State>> internal constructor(state: State) {
        private val allStates = state.declaringJavaClass.enumConstants!!.toList()

        /** Every state, including the destination. Changing to the current state does nothing. */
        val any: Sources<State> get() = Sources(allStates, ::onDefined)

        fun from(vararg states: State): Sources<State> = Sources(states.toList(), ::onDefined)

        internal open fun onDefined(transition: Transition<State>) {}
    }

    class Sources<State : Enum<State>> internal constructor(
        private val states: List<State>,
        private val onDefined: (Transition<State>) -> Unit,
    ) {
        init {
            require(states.isNotEmpty()) { "A transition needs at least one source" }
        }

        infix fun to(destination: State): Transition<State> =
            Transition(states, destination).also(onDefined)
    }
}

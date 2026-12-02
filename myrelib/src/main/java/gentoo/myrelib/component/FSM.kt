package gentoo.myrelib.component

/** An opmode-thread state machine with optional transition callbacks and per-state ticks. */
class FSM<State : Enum<State>>(initialState: State) {
    constructor(initialState: State, config: FSM<State>.() -> Unit) : this(initialState) {
        config()
    }

    private var transitioning = false

    var state = initialState
        set(value) {
            if(field == value) return
            check(!transitioning) { "Cannot change FSM state inside a transition callback" }
            transitioning = true
            try {
                transition[field to value]?.invoke()
                field = value
            }
            finally {
                transitioning = false
            }
        }
    val transition = TransitionCallbacks<State>()
    val tick: MutableMap<State, () -> Unit> = mutableMapOf()

    /** Groups source states for a shared transition callback. */
    fun from(vararg states: State): List<State> {
        require(states.isNotEmpty()) { "A transition callback needs at least one source" }
        return states.toList()
    }

    fun tick() {
        tick[state]?.invoke()
    }

    class TransitionCallbacks<State : Enum<State>> internal constructor() :
        LinkedHashMap<Pair<State, State>, () -> Unit>() {
        operator fun set(group: Pair<List<State>, State>, callback: () -> Unit) {
            val (sources, destination) = group
            require(sources.isNotEmpty()) { "A transition callback needs at least one source" }
            for(source in sources) put(source to destination, callback)
        }
    }
}
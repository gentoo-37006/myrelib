package gentoo.myrelib.component

/** An opmode-thread state machine with optional transition callbacks and per-state ticks. */
class FSM<State : Enum<State>>(initialState: State) : Transition.Builder<State>(initialState) {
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
                transition.callbackFor(field, value)?.invoke()
                field = value
            }
            finally {
                transitioning = false
            }
        }
    val transition = TransitionCallbacks<State>()
    val tick: MutableMap<State, () -> Unit> = mutableMapOf()

    fun tick() {
        tick[state]?.invoke()
    }

    class TransitionCallbacks<State : Enum<State>> internal constructor() {
        private val callbacks = mutableMapOf<Pair<State, State>, () -> Unit>()

        operator fun set(transition: Transition<State>, callback: () -> Unit) {
            for(source in transition.sources) callbacks[source to transition.destination] = callback
        }

        /** Returns the callback shared by all sources of the transition. */
        operator fun get(transition: Transition<State>): (() -> Unit)? {
            val callback =
                callbackFor(transition.sources.first(), transition.destination) ?: return null
            return callback.takeIf {
                transition.sources.all {
                    callbackFor(
                        it,
                        transition.destination
                    ) === callback
                }
            }
        }

        fun clear() = callbacks.clear()

        internal fun callbackFor(source: State, destination: State): (() -> Unit)? =
            callbacks[source to destination]
    }
}

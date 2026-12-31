package gentoo.myrelib.component

import gentoo.myrelib.hardware.HardwareAccess

abstract class StatefulComponent<State : Enum<State>> : Component {
    protected abstract val fsm: FSM<State>

    var state: State
        get() = fsm.state
        protected set(value) {
            if(disabled) return
            fsm.state = value
        }

    protected constructor() : super()
    constructor(disabled: Boolean) : super(disabled)
    constructor(hardware: HardwareAccess, disabled: Boolean) : super(hardware, disabled)

    /** Applies the first rule matching the current state, after the rules are built. */
    protected fun changeState(matcher: Matcher<State>.() -> Unit) {
        if(disabled) return

        val rules = Matcher(state).apply(matcher)
        rules.selected?.let { state = it.destination }
    }

    override fun tick() {
        if(disabled) return
        fsm.tick()
    }

    /** Rules evaluated against the state captured when a changeState block begins. */
    class Matcher<State : Enum<State>> internal constructor(private val current: State) :
        Transition.Builder<State>(current) {
        internal var selected: Transition<State>? = null
            private set

        override fun onDefined(transition: Transition<State>) {
            if(selected == null && transition.matches(current)) selected = transition
        }
    }
}

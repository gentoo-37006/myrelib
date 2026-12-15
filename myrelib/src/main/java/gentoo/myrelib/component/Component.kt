package gentoo.myrelib.component

import gentoo.myrelib.hardware.HardwareAccess

/** A mechanism constructed for one opmode. */
abstract class Component(hardware: HardwareAccess, val disabled: Boolean) {
    protected val hardware: HardwareAccess = hardware.forComponent(disabled)

    private class Construction(val hardware: HardwareAccess, val disabled: Boolean)

    private constructor(context: Construction) : this(context.hardware, context.disabled)

    /** Captures this declaration's INIT values before subclass properties are initialized. */
    protected constructor() : this(takeConstruction())

    constructor(disabled: Boolean) : this(HardwareAccess.empty(), disabled)

    abstract fun tick()

    /** Releases resources at the end of the opmode, including for disabled components. */
    open fun release() {}

    companion object {
        private val pending = ThreadLocal<Construction>()

        private fun takeConstruction(): Construction {
            val context = pending.get() ?: error("Component() requires a robot component factory during FTC INIT")
            // A nested constructor must never inherit the enclosing component's hardware.
            pending.remove()
            return context
        }

        @PublishedApi
        internal fun <T : Component> construct(hardware: HardwareAccess, disabled: Boolean, factory: () -> T): T {
            check(pending.get() == null) { "A component factory is already awaiting construction" }
            pending.set(Construction(hardware, disabled))
            try {
                return factory()
            } finally {
                pending.remove()
            }
        }
    }
}

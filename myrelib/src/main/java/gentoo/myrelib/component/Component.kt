package gentoo.myrelib.component

import gentoo.myrelib.hardware.HardwareAccess

/** A mechanism constructed for one opmode. */
abstract class Component(hardware: HardwareAccess, val disabled: Boolean) {
    protected val hardware: HardwareAccess = hardware.forComponent(disabled)

    constructor(disabled: Boolean) : this(HardwareAccess.empty(), disabled)

    abstract fun tick()

    /** Releases resources at the end of the opmode, including for disabled components. */
    open fun release() {}
}

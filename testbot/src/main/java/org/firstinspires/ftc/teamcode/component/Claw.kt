package org.firstinspires.ftc.teamcode.component

import gentoo.myrelib.component.FSM
import gentoo.myrelib.component.StatefulComponent
import gentoo.myrelib.hardware.HardwareAccess
import gentoo.myrelib.hardware.Servo

class Claw(hardware: HardwareAccess, disabled: Boolean) : StatefulComponent<Claw.State>(hardware, disabled) {
    enum class State { CLOSED, OPEN }

    private val servo = Servo(hardware, HARDWARE_NAME)

    override val fsm = FSM(State.CLOSED) {
        transition[from(State.CLOSED) to State.OPEN]
    }

    fun open() = changeState { from(State.CLOSED) to State.OPEN }

    fun close() = changeState { from(State.OPEN) to State.CLOSED }

    override fun tick() {
        if(disabled) return
        super.tick()
        applyState()
    }

    private fun applyState() {
        servo.position = when(state) {
            State.CLOSED -> CLOSED_POSITION
            State.OPEN -> OPEN_POSITION
        }
    }

    override fun release() {
        if(!disabled) applyState()
    }

    companion object {
        const val HARDWARE_NAME = "testClaw"
        const val CLOSED_POSITION = 0.25
        const val OPEN_POSITION = 0.75
    }
}

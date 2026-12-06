package gentoo.myrelib.hardware

import com.qualcomm.robotcore.hardware.DcMotor
import com.qualcomm.robotcore.hardware.DcMotorEx
import com.qualcomm.robotcore.hardware.DcMotorSimple.Direction
import kotlin.math.abs

class Motor(private val hardware: HardwareAccess, name: String, config: Motor.() -> Unit) {
    constructor(hardware: HardwareAccess, name: String) : this(hardware, name, {})

    private var motor: DcMotorEx? = null
    /** null until this wrapper has commanded the device in its current direction */
    private var lastPower: Double? = null
    private val powerThreshold: Double = HardwareDefaults.POWER_WRITE_THRESHOLD

    var power: Double
        get() = lastPower ?: 0.0
        set(power) {
            if(power.isNaN() || (motor == null && hardware.managed)) return
            val last = lastPower
            if(last == null || abs(power - last) > powerThreshold || (power == 0.0 && last != 0.0)) {
                motor?.power = power
                lastPower = power
            }
        }

    val position: Int get() = motor?.currentPosition ?: 0

    val velocity: Double get() = motor?.velocity ?: 0.0

    var direction: Direction
        get() = motor?.direction ?: Direction.FORWARD
        set(value) {
            if(direction != value) {
                motor?.direction = value
                lastPower = null
            }
        }

    var mode: DcMotor.RunMode
        get() = motor?.mode ?: DcMotor.RunMode.RUN_WITHOUT_ENCODER
        set(value) {
            motor?.mode = value
        }

    var zeroPowerBehavior: DcMotor.ZeroPowerBehavior
        get() = motor?.zeroPowerBehavior ?: DcMotor.ZeroPowerBehavior.FLOAT
        set(value) {
            motor?.zeroPowerBehavior = value
        }

    init {
        hardware.bindDevice(DcMotorEx::class.java, name, attach = { device ->
            motor = device
            config()
        }, detach = {
            motor = null
            lastPower = null
        })
    }
}

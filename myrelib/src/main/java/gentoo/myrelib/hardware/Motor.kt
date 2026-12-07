package gentoo.myrelib.hardware

import com.qualcomm.robotcore.hardware.DcMotor
import com.qualcomm.robotcore.hardware.DcMotorImplEx
import com.qualcomm.robotcore.hardware.DcMotorSimple.Direction
import org.firstinspires.ftc.robotcore.external.navigation.CurrentUnit
import kotlin.math.abs

class Motor(hardware: HardwareAccess, name: String) {
    constructor(hardware: HardwareAccess, name: String, config: Motor.() -> Unit) : this(
        hardware,
        name
    ) {
        config()
    }

    private val motor: DcMotorImplEx? = hardware.get(name)

    /** Null until the first write in the current direction. */
    private var lastWrittenPower: Double? = null
    private val powerThreshold: Double = POWER_WRITE_THRESHOLD

    /** The latest requested power, including requests below the hardware write threshold. */
    var power: Double = 0.0
        set(power) {
            if(power.isNaN()) return
            field = power
            val last = lastWrittenPower
            if(last == null || abs(power - last) > powerThreshold || (power == 0.0 && last != 0.0)) {
                motor?.power = power
                lastWrittenPower = power
            }
        }

    val position: Int get() = motor?.currentPosition ?: 0

    val velocity: Double get() = motor?.velocity ?: 0.0

    var direction: Direction
        get() = motor?.direction ?: Direction.FORWARD
        set(value) {
            if(direction != value) {
                motor?.direction = value
                lastWrittenPower = null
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

    val current: Double get() = motor?.getCurrent(CurrentUnit.AMPS) ?: 0.0
}

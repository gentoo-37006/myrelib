package gentoo.myrelib.hardware

import com.qualcomm.robotcore.hardware.CRServoImplEx
import com.qualcomm.robotcore.hardware.DcMotorSimple.Direction
import kotlin.math.abs

class CrServo(hardware: HardwareAccess, name: String) {
    constructor(hardware: HardwareAccess, name: String, config: CrServo.() -> Unit) : this(
        hardware,
        name
    ) {
        config()
    }

    private val servo: CRServoImplEx? = hardware.get(name)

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
                servo?.power = power
                lastWrittenPower = power
            }
        }

    var direction: Direction
        get() = servo?.direction ?: Direction.FORWARD
        set(value) {
            if(direction != value) {
                servo?.direction = value
                lastWrittenPower = null
            }
        }
}

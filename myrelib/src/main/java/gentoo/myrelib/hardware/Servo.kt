package gentoo.myrelib.hardware

import com.qualcomm.robotcore.hardware.Servo.Direction
import com.qualcomm.robotcore.hardware.ServoImplEx
import kotlin.math.abs

class Servo(hardware: HardwareAccess, name: String) {
    constructor(hardware: HardwareAccess, name: String, config: Servo.() -> Unit) : this(
        hardware,
        name
    ) {
        config()
    }

    private val servo: ServoImplEx? = hardware.get(name)

    /** Null until the first write in the current direction. */
    private var lastWrittenPosition: Double? = null
    private val positionThreshold: Double = POSITION_WRITE_THRESHOLD

    /** The latest requested position, including requests below the hardware write threshold. */
    var position: Double = 0.0
        set(position) {
            if(position.isNaN()) return
            field = position
            val last = lastWrittenPosition
            if(last == null || abs(position - last) > positionThreshold) {
                servo?.position = position
                lastWrittenPosition = position
            }
        }

    var direction: Direction
        get() = servo?.direction ?: Direction.FORWARD
        set(value) {
            if(direction != value) {
                servo?.direction = value
                lastWrittenPosition = null
            }
        }
}

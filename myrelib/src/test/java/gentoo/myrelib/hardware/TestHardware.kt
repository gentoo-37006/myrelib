package gentoo.myrelib.hardware

import com.qualcomm.robotcore.hardware.DcMotor
import com.qualcomm.robotcore.hardware.DcMotorControllerEx
import com.qualcomm.robotcore.hardware.DcMotorImplEx
import com.qualcomm.robotcore.hardware.DcMotorSimple.Direction
import com.qualcomm.robotcore.hardware.HardwareDevice
import com.qualcomm.robotcore.hardware.HardwareMap
import com.qualcomm.robotcore.hardware.configuration.typecontainers.MotorConfigurationType
import java.lang.reflect.Proxy

/**
 * A root [HardwareAccess] whose FTC map contains no devices.
 *
 * Disabled components must replace this with an empty component scope before
 * their bodies run. If they accidentally retain or query the root scope, the
 * lookup fails and exposes the isolation regression.
 */
fun testHardwareScope(): HardwareAccess = HardwareAccess.from(HardwareMap(null, null))

/** Hardwareless scope for testing wrappers without a component owner. */
fun testEmptyHardwareScope(): HardwareAccess = HardwareAccess.empty()

internal fun testDeviceScope(device: HardwareDevice): HardwareAccess = HardwareAccess.from(
    object : HardwareMap(null, null) {
        override fun <T : Any?> get(classOrInterface: Class<out T>, deviceName: String): T {
            require(deviceName == "device")
            return requireNotNull(classOrInterface.cast(device))
        }
    }
)

/** Runs the SDK motor against a controller that records hardware writes. */
internal class RecordingMotor(initialPower: Double = 0.0) {
    val writes = mutableListOf<Double>()
    private val controller = Proxy.newProxyInstance(
        DcMotorControllerEx::class.java.classLoader,
        arrayOf(DcMotorControllerEx::class.java),
    ) { _, method, args ->
        when(method.name) {
            "setMotorType" -> null
            "getMotorMode" -> DcMotor.RunMode.RUN_WITHOUT_ENCODER
            "setMotorPower" -> {
                writes += args!![1] as Double
                null
            }
            "getMotorPower" -> writes.lastOrNull() ?: initialPower
            else -> error("Unexpected motor controller call: ${method.name}")
        }
    } as DcMotorControllerEx
    val device = DcMotorImplEx(controller, 0, Direction.FORWARD, MotorConfigurationType())
}

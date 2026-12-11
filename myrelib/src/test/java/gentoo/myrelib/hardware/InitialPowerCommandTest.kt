package gentoo.myrelib.hardware

import com.qualcomm.robotcore.hardware.CRServoImplEx
import com.qualcomm.robotcore.hardware.ServoControllerEx
import com.qualcomm.robotcore.hardware.configuration.typecontainers.ServoConfigurationType
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Checks actual device writes, rather than only the wrappers' cached values. */
class InitialPowerCommandTest {
    @Test
    fun `first motor stop reaches hardware with unknown prior power`() {
        val hardware = RecordingMotor(initialPower = 0.6)
        val motor = Motor(testDeviceScope(hardware.device), "device")

        motor.power = 0.0
        motor.power = 0.0

        assertEquals(listOf(0.0), hardware.writes)
        assertEquals(0.0, hardware.device.power, 1e-9)
    }

    @Test
    fun `motor commits a small first command then throttles changes and always stops`() {
        val hardware = RecordingMotor()
        val motor = Motor(testDeviceScope(hardware.device), "device")
        val initialPower = POWER_WRITE_THRESHOLD / 2
        val requestedPower = POWER_WRITE_THRESHOLD * 0.75

        motor.power = initialPower
        motor.power = requestedPower
        assertEquals(listOf(initialPower), hardware.writes)
        assertEquals(requestedPower, motor.power, 1e-9)

        motor.power = 0.0
        assertEquals(listOf(initialPower, 0.0), hardware.writes)
        assertEquals(0.0, hardware.device.power, 1e-9)
    }

    @Test
    fun `a slow power ramp crosses the motor threshold relative to each write`() {
        val hardware = RecordingMotor()
        val motor = Motor(testDeviceScope(hardware.device), "device")
        val step = POWER_WRITE_THRESHOLD * 0.4
        motor.power = 0.0

        for(power in listOf(step, 2 * step, POWER_WRITE_THRESHOLD)) {
            motor.power = power
            assertEquals(power, motor.power, 1e-9)
            assertEquals(listOf(0.0), hardware.writes)
        }

        motor.power = 3 * step
        motor.power = 4 * step
        motor.power = 5 * step
        assertEquals(5 * step, motor.power, 1e-9)
        assertEquals(listOf(0.0, 3 * step), hardware.writes)

        motor.power = 6 * step
        assertEquals(listOf(0.0, 3 * step, 6 * step), hardware.writes)
    }

    @Test
    fun `first continuous servo stop reaches hardware with unknown prior power`() {
        val hardware = RecordingServo()
        val servo = CrServo(testDeviceScope(hardware.device), "device") { power = 0.0 }

        servo.power = 0.0

        // The SDK translates CRServo power 0 to controller position 0.5.
        assertEquals(listOf(0.5), hardware.positions)
        assertEquals(0.0, hardware.device.power, 1e-9)
    }

    @Test
    fun `continuous servo commits a small first command then throttles changes and always stops`() {
        val hardware = RecordingServo()
        val servo = CrServo(testDeviceScope(hardware.device), "device")
        val initialPower = -POWER_WRITE_THRESHOLD / 2
        val requestedPower = -POWER_WRITE_THRESHOLD * 0.75

        servo.power = initialPower
        servo.power = requestedPower
        assertEquals(1, hardware.positions.size)
        assertEquals(initialPower, hardware.device.power, 1e-9)
        assertEquals(requestedPower, servo.power, 1e-9)

        servo.power = 0.0
        assertEquals(2, hardware.positions.size)
        assertEquals(0.5, hardware.positions.last(), 1e-9)
        assertEquals(0.0, hardware.device.power, 1e-9)

        servo.power = -POWER_WRITE_THRESHOLD / 2
        servo.power = -POWER_WRITE_THRESHOLD
        assertEquals(-POWER_WRITE_THRESHOLD, servo.power, 1e-9)
        assertEquals(2, hardware.positions.size)

        val rampedPower = -POWER_WRITE_THRESHOLD * 1.5
        servo.power = rampedPower
        assertEquals(3, hardware.positions.size)
        assertEquals(rampedPower, hardware.device.power, 1e-9)
    }

    @Test
    fun `NaN is ignored without consuming the first power command`() {
        val motorHardware = RecordingMotor()
        val servoHardware = RecordingServo()
        val motor = Motor(testDeviceScope(motorHardware.device), "device")
        val servo = CrServo(testDeviceScope(servoHardware.device), "device")

        motor.power = Double.NaN
        servo.power = Double.NaN
        assertTrue(motorHardware.writes.isEmpty())
        assertTrue(servoHardware.positions.isEmpty())

        motor.power = 0.0
        servo.power = 0.0
        assertEquals(listOf(0.0), motorHardware.writes)
        assertEquals(listOf(0.5), servoHardware.positions)
    }
}

private class RecordingServo {
    val positions = mutableListOf<Double>()
    private var position = 0.8
    private val controller = Proxy.newProxyInstance(
        ServoControllerEx::class.java.classLoader,
        arrayOf(ServoControllerEx::class.java),
    ) { _, method, args ->
        when(method.name) {
            "setServoType" -> null
            "setServoPosition" -> {
                position = args!![1] as Double
                positions += position
                null
            }
            "getServoPosition" -> position
            else -> error("Unexpected servo controller call: ${method.name}")
        }
    } as ServoControllerEx
    val device = CRServoImplEx(controller, 0, ServoConfigurationType())
}

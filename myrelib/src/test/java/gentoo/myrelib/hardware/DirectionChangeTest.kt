package gentoo.myrelib.hardware

import com.qualcomm.robotcore.hardware.CRServoImplEx
import com.qualcomm.robotcore.hardware.DcMotorSimple.Direction
import com.qualcomm.robotcore.hardware.PwmControl.PwmRange
import com.qualcomm.robotcore.hardware.ServoControllerEx
import com.qualcomm.robotcore.hardware.ServoImplEx
import com.qualcomm.robotcore.hardware.configuration.typecontainers.ServoConfigurationType
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Test
import com.qualcomm.robotcore.hardware.Servo.Direction as ServoDirection

/** Use the SDK devices so their direction-to-controller mapping is exercised too. */
class DirectionChangeTest {
    @Test
    fun `motor resends power after changing direction`() {
        val hardware = RecordingMotor()
        val motor = Motor(testDeviceScope(hardware.device), "device")
        motor.power = 0.6

        motor.direction = Direction.REVERSE
        assertWrites(listOf(0.6), hardware.writes)
        motor.power = Double.NaN
        motor.power = 0.6

        assertWrites(listOf(0.6, -0.6), hardware.writes)

        // Reassigning the same direction must retain normal write throttling.
        val nextPower = 0.6 + POWER_WRITE_THRESHOLD / 2
        motor.direction = Direction.REVERSE
        motor.power = nextPower
        assertWrites(listOf(0.6, -0.6), hardware.writes)

        // A direction change also admits a command below the usual threshold.
        motor.direction = Direction.FORWARD
        assertEquals(nextPower, motor.power, 1e-9)
        motor.power = nextPower
        assertWrites(listOf(0.6, -0.6, nextPower), hardware.writes)
    }

    @Test
    fun `continuous servo resends power after changing direction`() {
        val hardware = ServoOutput()
        val device = CRServoImplEx(hardware.controller, 0, ServoConfigurationType())
        val servo = CrServo(testDeviceScope(device), "device")
        servo.power = 0.6

        servo.direction = Direction.REVERSE
        assertWrites(listOf(0.8), hardware.positions)
        servo.power = Double.NaN
        servo.power = 0.6

        assertWrites(listOf(0.8, 0.2), hardware.positions)

        val nextPower = 0.6 + POWER_WRITE_THRESHOLD / 2
        servo.direction = Direction.REVERSE
        servo.power = nextPower
        assertWrites(listOf(0.8, 0.2), hardware.positions)

        servo.direction = Direction.FORWARD
        servo.power = nextPower
        assertWrites(listOf(0.8, 0.2, 0.5 + nextPower / 2), hardware.positions)
    }

    @Test
    fun `positional servo resends position after changing direction`() {
        val hardware = ServoOutput()
        val device = ServoImplEx(hardware.controller, 0, ServoConfigurationType())
        val servo = Servo(testDeviceScope(device), "device")
        servo.position = 0.7

        servo.direction = ServoDirection.REVERSE
        assertWrites(listOf(0.7), hardware.positions)
        servo.position = Double.NaN
        servo.position = 0.7

        assertWrites(listOf(0.7, 0.3), hardware.positions)

        val nextPosition = 0.7 + POSITION_WRITE_THRESHOLD / 2
        servo.direction = ServoDirection.REVERSE
        servo.position = nextPosition
        assertWrites(listOf(0.7, 0.3), hardware.positions)

        servo.direction = ServoDirection.FORWARD
        servo.position = nextPosition
        assertWrites(listOf(0.7, 0.3, nextPosition), hardware.positions)
    }

    @Test
    fun `positional servo resends position after changing its PWM range`() {
        val hardware = ServoOutput()
        val device = ServoImplEx(hardware.controller, 0, ServoConfigurationType())
        val servo = Servo(testDeviceScope(device), "device")
        servo.position = 0.7

        servo.pwmRange = PwmRange(500.0, 2500.0)
        assertEquals(PwmRange(500.0, 2500.0), servo.pwmRange)
        servo.position = 0.7
        assertWrites(listOf(0.7, 0.7), hardware.positions)

        servo.pwmRange = PwmRange(500.0, 2500.0)
        servo.position = 0.7
        assertWrites(listOf(0.7, 0.7), hardware.positions)
    }

    @Test
    fun `a slow position ramp crosses the servo threshold relative to the last write`() {
        val hardware = ServoOutput()
        val device = ServoImplEx(hardware.controller, 0, ServoConfigurationType())
        val servo = Servo(testDeviceScope(device), "device")
        val start = 0.5
        val step = POSITION_WRITE_THRESHOLD * 0.4
        servo.position = start

        servo.position = start + step
        servo.position = start + 2 * step
        assertEquals(start + 2 * step, servo.position, 1e-9)
        assertWrites(listOf(start), hardware.positions)

        servo.position = start + 3 * step
        servo.position = start + 4 * step
        assertEquals(start + 4 * step, servo.position, 1e-9)
        assertWrites(listOf(start, start + 3 * step), hardware.positions)
    }

    @Test
    fun `changing direction stays safe without hardware`() {
        val motor = Motor(testEmptyHardwareScope(), "unused")
        val continuous = CrServo(testEmptyHardwareScope(), "unused")
        val positional = Servo(testEmptyHardwareScope(), "unused")

        motor.direction = Direction.REVERSE
        continuous.direction = Direction.REVERSE
        positional.direction = ServoDirection.REVERSE
        motor.power = 0.0
        continuous.power = 0.0
        positional.position = 0.0

        assertEquals(Direction.FORWARD, motor.direction)
        assertEquals(Direction.FORWARD, continuous.direction)
        assertEquals(ServoDirection.FORWARD, positional.direction)
        assertEquals(0.0, motor.power, 0.0)
        assertEquals(0.0, continuous.power, 0.0)
        assertEquals(0.0, positional.position, 0.0)
    }
}

private fun assertWrites(expected: List<Double>, actual: List<Double>) {
    assertEquals("controller writes: $actual", expected.size, actual.size)
    expected.zip(actual).forEach { (wanted, received) -> assertEquals(wanted, received, 1e-9) }
}

private class ServoOutput {
    val positions = mutableListOf<Double>()
    private var pwmRange = PwmRange.defaultRange
    val controller = Proxy.newProxyInstance(
        ServoControllerEx::class.java.classLoader,
        arrayOf(ServoControllerEx::class.java),
    ) { _, method, args ->
        when(method.name) {
            "setServoType", "forgetLastKnownPosition" -> null
            "getServoPwmRange" -> pwmRange
            "setServoPwmRange" -> {
                pwmRange = args!![1] as PwmRange
                null
            }
            "setServoPosition" -> {
                positions += args!![1] as Double
                null
            }
            else -> error("Unexpected servo controller call: ${method.name}")
        }
    } as ServoControllerEx
}

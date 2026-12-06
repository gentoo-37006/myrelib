package gentoo.myrelib.hardware

import com.qualcomm.robotcore.hardware.CRServoImplEx
import com.qualcomm.robotcore.hardware.DcMotorEx
import com.qualcomm.robotcore.hardware.HardwareDevice
import com.qualcomm.robotcore.hardware.HardwareMap
import com.qualcomm.robotcore.hardware.ServoControllerEx
import com.qualcomm.robotcore.hardware.ServoImplEx
import com.qualcomm.robotcore.hardware.configuration.typecontainers.ServoConfigurationType
import gentoo.myrelib.component.Component
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Checks actual device writes, rather than only the wrappers' cached values. */
class InitialPowerCommandTest {
    @Test
    fun `component wrappers bind each session and reset their command caches`() {
        var configurations = 0
        val component = object : Component() {
            val motor = Motor(hardware, "motor") { configurations++ }
            val servo = Servo(hardware, "servo")
            val roller = CrServo(hardware, "roller")
            override fun tick() {
                motor.power = 0.005
                servo.position = 0.005
                roller.power = 0.005
            }
            override fun onDetach() {
                motor.power = 0.0
                roller.power = 0.0
            }
        }

        repeat(2) { session ->
            val motor = RecordingMotor()
            val servo = RecordingServo()
            val roller = RecordingServo()
            var lookups = 0
            val devices = mapOf("motor" to motor.device, "servo" to servo.positional, "roller" to roller.device)
            val source = HardwareAccess.from(object : HardwareMap(null, null) {
                override fun <T : Any?> get(classOrInterface: Class<out T>, deviceName: String): T {
                    lookups++
                    return requireNotNull(classOrInterface.cast(devices.getValue(deviceName)))
                }
            })

            component.tick()
            component.attach(source, disabled = true)
            component.tick()
            component.detach()
            assertEquals(0, lookups)
            assertEquals(session, configurations)

            component.attach(source, disabled = false)
            assertEquals(3, lookups)
            assertEquals(session + 1, configurations)
            assertTrue(motor.writes.isEmpty())
            assertTrue(servo.positions.isEmpty())
            assertTrue(roller.positions.isEmpty())
            repeat(2) { component.tick() }
            component.detach()
            component.tick()

            assertEquals(listOf(0.005, 0.0), motor.writes)
            assertEquals(listOf(0.005), servo.positions)
            assertEquals(2, roller.positions.size)
            assertEquals(0.5025, roller.positions.first(), 1e-9)
            assertEquals(0.5, roller.positions.last(), 1e-9)
            assertEquals(0.0, component.motor.power, 0.0)
            assertEquals(0.0, component.servo.position, 0.0)
            assertEquals(0.0, component.roller.power, 0.0)
        }
    }

    @Test
    fun `failed wrapper configuration can be cleaned up and retried`() {
        val first = RecordingMotor()
        val second = RecordingMotor()
        val failure = IllegalStateException("configuration failed")
        var attempts = 0
        val component = object : Component() {
            private val motor = Motor(hardware, "device") {
                power = 0.005
                if(++attempts == 1) throw failure
            }
            override fun tick() { motor.power = 0.5 }
            override fun onDetach() { motor.power = 0.0 }
        }

        val thrown = assertThrows(IllegalStateException::class.java) {
            component.attach(deviceScope(first.device), disabled = false)
        }
        assertSame(failure, thrown)
        component.detach()
        component.tick()
        assertEquals(listOf(0.005, 0.0), first.writes)

        component.attach(deviceScope(second.device), disabled = false)
        component.detach()
        assertEquals(listOf(0.005, 0.0), second.writes)
        assertEquals(2, attempts)
    }

    @Test
    fun `first motor stop reaches hardware with unknown prior power`() {
        val hardware = RecordingMotor()
        val motor = Motor(deviceScope(hardware.device), "device")

        motor.power = 0.0
        motor.power = 0.0

        assertEquals(listOf(0.0), hardware.writes)
        assertEquals(0.0, hardware.device.power, 1e-9)
    }

    @Test
    fun `motor commits a small first command then throttles changes and always stops`() {
        val hardware = RecordingMotor()
        val motor = Motor(deviceScope(hardware.device), "device")

        motor.power = 0.005
        motor.power = 0.006
        assertEquals(listOf(0.005), hardware.writes)
        assertEquals(0.005, motor.power, 1e-9)

        motor.power = 0.0
        assertEquals(listOf(0.005, 0.0), hardware.writes)
        assertEquals(0.0, hardware.device.power, 1e-9)
    }

    @Test
    fun `first continuous servo stop reaches hardware with unknown prior power`() {
        val hardware = RecordingServo()
        val servo = CrServo(deviceScope(hardware.device), "device") { power = 0.0 }

        servo.power = 0.0

        // The SDK translates CRServo power 0 to controller position 0.5.
        assertEquals(listOf(0.5), hardware.positions)
        assertEquals(0.0, hardware.device.power, 1e-9)
    }

    @Test
    fun `continuous servo commits a small first command then throttles changes and always stops`() {
        val hardware = RecordingServo()
        val servo = CrServo(deviceScope(hardware.device), "device")

        servo.power = -0.005
        servo.power = -0.006
        assertEquals(1, hardware.positions.size)
        assertEquals(-0.005, hardware.device.power, 1e-9)
        assertEquals(-0.005, servo.power, 1e-9)

        servo.power = 0.0
        assertEquals(2, hardware.positions.size)
        assertEquals(0.5, hardware.positions.last(), 1e-9)
        assertEquals(0.0, hardware.device.power, 1e-9)
    }

    @Test
    fun `NaN is ignored without consuming the first power command`() {
        val motorHardware = RecordingMotor()
        val servoHardware = RecordingServo()
        val motor = Motor(deviceScope(motorHardware.device), "device")
        val servo = CrServo(deviceScope(servoHardware.device), "device")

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

private fun deviceScope(device: HardwareDevice): HardwareAccess = HardwareAccess.from(
    object : HardwareMap(null, null) {
        override fun <T : Any?> get(classOrInterface: Class<out T>, deviceName: String): T {
            require(deviceName == "device")
            return requireNotNull(classOrInterface.cast(device))
        }
    }
)

private class RecordingMotor {
    val writes = mutableListOf<Double>()
    private var power = 0.6
    val device = Proxy.newProxyInstance(
        DcMotorEx::class.java.classLoader,
        arrayOf(DcMotorEx::class.java),
    ) { _, method, args ->
        when(method.name) {
            "setPower" -> {
                power = args!![0] as Double
                writes += power
                null
            }
            "getPower" -> power
            else -> error("Unexpected motor call: ${method.name}")
        }
    } as DcMotorEx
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
    val positional = ServoImplEx(controller, 1, ServoConfigurationType())
}

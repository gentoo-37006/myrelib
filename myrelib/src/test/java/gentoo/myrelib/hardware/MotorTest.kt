package gentoo.myrelib.hardware

import org.junit.Assert.assertEquals
import org.junit.Test

class MotorTest {
    private fun motor() = Motor(testEmptyHardwareScope(), "unused")

    @Test
    fun `a fresh motor reads zero`() {
        assertEquals(0.0, motor().power, 1e-9)
    }

    @Test
    fun `power reports the requested value without hardware`() {
        val motor = motor()
        motor.power = 0.5
        assertEquals(0.5, motor.power, 1e-9)
    }

    @Test
    fun `a small change still updates requested power`() {
        val motor = motor()
        motor.power = 0.5
        motor.power = 0.505
        assertEquals(0.505, motor.power, 1e-9)
    }

    @Test
    fun `requesting a stop clears the cached power`() {
        val motor = motor()
        motor.power = 0.005
        assertEquals(0.005, motor.power, 1e-9)

        motor.power = 0.0
        assertEquals(0.0, motor.power, 1e-9)
    }

    @Test
    fun `setting zero when already stopped stays stopped`() {
        val motor = motor()
        motor.power = 0.0
        assertEquals(0.0, motor.power, 1e-9)
    }

    @Test
    fun `negative power works the same way`() {
        val motor = motor()
        motor.power = -0.5
        assertEquals(-0.5, motor.power, 1e-9)
        motor.power = -0.505
        assertEquals(-0.505, motor.power, 1e-9)
        motor.power = 0.0
        assertEquals(0.0, motor.power, 1e-9)
    }

    @Test
    fun `a disabled motor reports harmless defaults instead of throwing`() {
        val motor = motor()
        assertEquals(0, motor.position)
    }
}

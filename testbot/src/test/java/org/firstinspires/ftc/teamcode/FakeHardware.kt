package org.firstinspires.ftc.teamcode

import android.content.Context
import com.qualcomm.robotcore.hardware.HardwareMap
import com.qualcomm.robotcore.hardware.ServoControllerEx
import com.qualcomm.robotcore.hardware.ServoImplEx
import com.qualcomm.robotcore.hardware.configuration.typecontainers.ServoConfigurationType
import gentoo.myrelib.hardware.HardwareAccess
import org.firstinspires.ftc.teamcode.component.Claw
import java.lang.reflect.Proxy

/** An FTC map seam that avoids the SDK's Android/native lookup implementation. */
internal class FakeHardware(context: Context? = null) {
    val positions = mutableListOf<Double>()

    private val controller = Proxy.newProxyInstance(
        ServoControllerEx::class.java.classLoader,
        arrayOf(ServoControllerEx::class.java),
    ) { _, method, arguments ->
        when(method.name) {
            "setServoType" -> null
            "setServoPosition" -> {
                positions += arguments!![1] as Double
                null
            }
            "getServoPosition" -> positions.lastOrNull() ?: 0.0
            else -> error("Unexpected servo controller call: ${method.name}")
        }
    } as ServoControllerEx
    private val servo = ServoImplEx(controller, 0, ServoConfigurationType())

    val map = object : HardwareMap(context, null) {
        override fun <T : Any?> getAll(type: Class<out T>): MutableList<T> = mutableListOf()

        override fun <T : Any?> get(classOrInterface: Class<out T>, deviceName: String): T {
            require(deviceName == Claw.HARDWARE_NAME) { "Unexpected device: $deviceName" }
            return requireNotNull(classOrInterface.cast(this@FakeHardware.servo))
        }
    }
    val access = HardwareAccess.from(map)
}

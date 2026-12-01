package gentoo.myrelib.processor

import com.qualcomm.robotcore.eventloop.opmode.AnnotatedOpModeManager
import com.qualcomm.robotcore.eventloop.opmode.Autonomous
import com.qualcomm.robotcore.eventloop.opmode.OpModeRegistrar
import com.qualcomm.robotcore.eventloop.opmode.TeleOp
import gentoo.myrelib.opmode.annotation.Auton
import gentoo.myrelib.opmode.annotation.Teleop
import gentoo.myrelib.robot.BaseRobot
import gentoo.myrelib.util.Alliance
import java.io.File

fun main(args: Array<String>) {
    val output = File(args.single())
    val alliances = Alliance.entries.joinToString { "\"${it.name}\"" }
    output.parentFile.mkdirs()
    output.writeText(
        """
        package gentoo.myrelib.processor

        internal const val AUTON_ANNOTATION = "${requireNotNull(Auton::class.qualifiedName)}"
        internal const val TELEOP_ANNOTATION = "${requireNotNull(Teleop::class.qualifiedName)}"
        internal const val BASE_ROBOT_CLASS = "${requireNotNull(BaseRobot::class.qualifiedName)}"
        internal const val ALLIANCE_CLASS = "${requireNotNull(Alliance::class.qualifiedName)}"
        internal const val FTC_AUTONOMOUS_ANNOTATION = "${requireNotNull(Autonomous::class.qualifiedName)}"
        internal const val FTC_TELEOP_ANNOTATION = "${requireNotNull(TeleOp::class.qualifiedName)}"
        internal const val FTC_REGISTRAR_ANNOTATION = "${requireNotNull(OpModeRegistrar::class.qualifiedName)}"
        internal const val FTC_ANNOTATED_OPMODE_MANAGER = "${requireNotNull(AnnotatedOpModeManager::class.qualifiedName)}"
        internal val ALLIANCE_NAMES = listOf($alliances)
        """.trimIndent() + "\n"
    )
}

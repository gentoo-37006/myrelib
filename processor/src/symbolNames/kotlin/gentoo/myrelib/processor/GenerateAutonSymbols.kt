package gentoo.myrelib.processor

import com.qualcomm.robotcore.eventloop.opmode.Autonomous
import com.qualcomm.robotcore.eventloop.opmode.TeleOp
import gentoo.myrelib.opmode.annotation.Auton
import gentoo.myrelib.opmode.annotation.Teleop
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
        internal const val ALLIANCE_CLASS = "${requireNotNull(Alliance::class.qualifiedName)}"
        internal const val FTC_AUTONOMOUS_ANNOTATION = "${requireNotNull(Autonomous::class.qualifiedName)}"
        internal const val FTC_TELEOP_ANNOTATION = "${requireNotNull(TeleOp::class.qualifiedName)}"
        internal val ALLIANCE_NAMES = listOf($alliances)
        """.trimIndent() + "\n"
    )
}

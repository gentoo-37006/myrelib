package gentoo.myrelib.network

import android.content.Context
import com.google.gson.Gson
import com.qualcomm.robotcore.util.WebHandlerManager
import fi.iki.elonen.NanoHTTPD
import fi.iki.elonen.NanoHTTPD.Response.Status
import org.firstinspires.ftc.ftccommon.external.WebHandlerRegistrar
import org.firstinspires.ftc.robotcore.internal.system.AppUtil
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipInputStream

/** Lets yb send Sloth payloads over the robot's Wi-Fi, in apps with Sloth. */
object SlothUploadWebHandler {
    @JvmStatic
    @WebHandlerRegistrar
    fun register(context: Context, manager: WebHandlerManager) {
        try {
            Class.forName("dev.frozenmilk.sinister.SlothTeamCodeLoader", false, javaClass.classLoader)
        } catch (_: ClassNotFoundException) {
            return
        }

        val receiver = SlothUploadReceiver(File(AppUtil.FIRST_FOLDER, "dairy/sloth"))
        manager.register("/yb/sloth") { session -> receiver.respond(session) }
    }
}

private val HEX_DIGEST = Regex("[0-9a-f]{64}")

/** Anyone on the robot's Wi-Fi may upload; the Wi-Fi password is the only lock. */
internal class SlothUploadReceiver(private val directory: File) {
    private val gson = Gson()

    @Synchronized
    fun respond(session: NanoHTTPD.IHTTPSession): NanoHTTPD.Response = when (session.method) {
        NanoHTTPD.Method.GET -> json(Status.OK, mapOf("endpoint" to "yb sloth upload", "version" to 4))
        NanoHTTPD.Method.PUT -> receive(session)
        else -> reject(Status.METHOD_NOT_ALLOWED, "Use GET to check the page or PUT to upload.").apply {
            addHeader("Allow", "GET, PUT")
        }
    }

    private fun receive(session: NanoHTTPD.IHTTPSession): NanoHTTPD.Response {
        val digest = session.parameters["sha256"]?.singleOrNull()
        if (digest == null || !HEX_DIGEST.matches(digest)) {
            return reject(Status.BAD_REQUEST, "Send the payload's SHA-256 as the sha256 parameter.")
        }

        val length = session.headers["content-length"]?.toIntOrNull()
        if (length == null || length !in 1..MAX_BYTES) {
            return reject(Status.BAD_REQUEST, "Send a Content-Length between 1 and $MAX_BYTES bytes.")
        }
        val payload = ByteArray(length)
        try {
            DataInputStream(session.inputStream).readFully(payload)
        } catch (_: IOException) {
            return reject(Status.BAD_REQUEST, "The upload ended before the whole payload arrived.")
        }
        if (sha256(payload) != digest || !containsDex(payload)) {
            return reject(Status.BAD_REQUEST, "The upload must match its SHA-256 and contain classes.dex.")
        }
        if (!directory.isDirectory && !directory.mkdirs()) {
            return reject(Status.INTERNAL_ERROR, "Could not create the Sloth directory.")
        }
        if (File(directory, "sloth.lock").exists()) {
            return reject(Status.CONFLICT, "Sloth is already staging a load.")
        }

        // Sloth 0.3.2 watches file creation and retries opening the new jar while it is written.
        val file = File(directory, "yb-${UUID.randomUUID()}.jar")
        return try {
            file.writeBytes(payload)
            json(Status.ACCEPTED, mapOf("ok" to true, "sha256" to digest))
        } catch (_: IOException) {
            file.delete()
            reject(Status.INTERNAL_ERROR, "Could not write the Sloth payload.")
        }
    }

    private fun containsDex(payload: ByteArray): Boolean = try {
        ZipInputStream(ByteArrayInputStream(payload)).use { zip ->
            val dex = generateSequence { zip.nextEntry }.firstOrNull { it.name == "classes.dex" && !it.isDirectory }
            dex != null && DataInputStream(zip).readInt() == 0x6465780a // dex\n
        }
    } catch (_: IOException) {
        false
    }

    private fun reject(status: Status, reason: String) = json(status, mapOf("ok" to false, "error" to reason))

    private fun json(status: Status, values: Map<String, Any>) =
        NanoHTTPD.newFixedLengthResponse(status, "application/json", gson.toJson(values)).apply {
            addHeader("Cache-Control", "no-store")
        }

    private fun sha256(bytes: ByteArray) = hex(MessageDigest.getInstance("SHA-256").digest(bytes))

    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }

    private companion object {
        const val MAX_BYTES = 32 * 1024 * 1024
    }
}

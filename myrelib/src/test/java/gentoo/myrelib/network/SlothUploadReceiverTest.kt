package gentoo.myrelib.network

import com.google.gson.JsonParser
import fi.iki.elonen.NanoHTTPD
import fi.iki.elonen.NanoHTTPD.Method.GET
import fi.iki.elonen.NanoHTTPD.Method.PUT
import fi.iki.elonen.NanoHTTPD.Response.Status
import java.io.ByteArrayOutputStream
import java.lang.reflect.Proxy
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SlothUploadReceiverTest {
    @get:Rule val temporary = TemporaryFolder()

    private val payload = ByteArrayOutputStream().also { output ->
        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry("classes.dex"))
            zip.write("dex\n".toByteArray())
        }
    }.toByteArray()

    @Test
    fun `an intact payload is staged for Sloth without any pairing`() {
        val directory = temporary.newFolder()
        val receiver = SlothUploadReceiver(directory)

        assertEquals(4, JsonParser().parse(receiver.respond(request(GET)).data.bufferedReader()).asJsonObject["version"].asInt)
        assertEquals(Status.ACCEPTED, receiver.respond(upload(sha256(payload), payload)).status)
        assertArrayEquals(payload, directory.listFiles()!!.single().readBytes())
    }

    @Test
    fun `a payload must arrive intact before Sloth can see it`() {
        val directory = temporary.newFolder()
        val receiver = SlothUploadReceiver(directory)

        val damaged = payload.copyOf().apply { this[0] = 0 }
        assertEquals(Status.BAD_REQUEST, receiver.respond(upload(sha256(payload), damaged)).status)
        assertEquals(Status.BAD_REQUEST, receiver.respond(upload("not a digest", payload)).status)
        assertTrue(directory.listFiles().orEmpty().isEmpty())
    }

    private fun upload(digest: String, body: ByteArray) = request(
        PUT, mapOf("content-length" to payload.size.toString()), mapOf("sha256" to listOf(digest)), body,
    )

    private fun request(
        method: NanoHTTPD.Method,
        headers: Map<String, String> = emptyMap(),
        params: Map<String, List<String>> = emptyMap(),
        body: ByteArray? = null,
    ): NanoHTTPD.IHTTPSession = Proxy.newProxyInstance(
        NanoHTTPD.IHTTPSession::class.java.classLoader, arrayOf(NanoHTTPD.IHTTPSession::class.java),
    ) { _, member, _ ->
        when (member.name) {
            "getMethod" -> method
            "getHeaders" -> headers
            "getParameters" -> params
            "getInputStream" -> checkNotNull(body).inputStream()
            else -> error("Unexpected request access: ${member.name}")
        }
    } as NanoHTTPD.IHTTPSession

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}

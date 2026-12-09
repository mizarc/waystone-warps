package dev.mizarc.waystonewarps.infrastructure.update

import com.sun.net.httpserver.HttpServer
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.http.HttpClient
import java.nio.file.Files
import java.security.MessageDigest
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** A tiny local HTTP server (JDK only) that plays the part of GitHub's download address. */
class StagerServer : AutoCloseable {
    private val server = HttpServer.create(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0)
    private val gate = CountDownLatch(1)
    val requests = AtomicInteger()
    val base: String get() = "http://127.0.0.1:${server.address.port}"

    init {
        server.executor = Executors.newCachedThreadPool()
        server.start()
    }

    /** Answers [status] with [body]; [declaredLength] larger than the body makes a truncated download. */
    fun serve(path: String, status: Int = 200, body: ByteArray = ByteArray(0), declaredLength: Long = body.size.toLong()) {
        server.createContext(path) { ex ->
            requests.incrementAndGet()
            ex.sendResponseHeaders(status, if (declaredLength == 0L) -1 else declaredLength)
            if (declaredLength != 0L) runCatching { ex.responseBody.use { it.write(body) } }
            ex.close()
        }
    }

    fun redirect(path: String, to: String) {
        server.createContext(path) { ex ->
            requests.incrementAndGet()
            ex.responseHeaders.add("Location", to)
            ex.sendResponseHeaders(302, -1)
            ex.close()
        }
    }

    /** Never answers until the server is closed. */
    fun hang(path: String) {
        server.createContext(path) { ex ->
            requests.incrementAndGet()
            gate.await(30, TimeUnit.SECONDS)
            ex.close()
        }
    }

    override fun close() {
        gate.countDown()
        server.stop(0)
        (server.executor as ExecutorService).shutdownNow()
    }
}

fun jarBytes(pluginYml: String? = "name: WaystoneWarps\nmain: x.Y\nversion: 2.0\n"): ByteArray {
    val out = ByteArrayOutputStream()
    ZipOutputStream(out).use { zip ->
        zip.putNextEntry(ZipEntry("other.txt")); zip.write("x".toByteArray()); zip.closeEntry()
        if (pluginYml != null) { zip.putNextEntry(ZipEntry("plugin.yml")); zip.write(pluginYml.toByteArray()); zip.closeEntry() }
    }
    return out.toByteArray()
}

fun sha256Hex(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

enum class Trust { ALL, MAIN_ONLY, NOTHING }

/** One server, one empty update folder (not created yet), and a stager that trusts the addresses [trust] names. */
class StagerFixture(
    trust: Trust = Trust.ALL,
    maxBytes: Long = 1_000_000,
    timeoutMillis: Long = 5_000
) : AutoCloseable {
    val server = StagerServer()
    val currentJar = "WaystoneWarps-1.0.jar"
    val folder: File = File(Files.createTempDirectory("ww-update").toFile(), "update")
    private var otherServer: StagerServer? = null
    val other: StagerServer get() = otherServer ?: StagerServer().also { otherServer = it }
    private val http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL)
        .connectTimeout(Duration.ofSeconds(5)).build()
    private val trusted: (String) -> Boolean = when (trust) {
        Trust.ALL -> { url -> url.startsWith(server.base) || otherServer?.let { url.startsWith(it.base) } == true }
        Trust.MAIN_ONLY -> { url -> url.startsWith(server.base) }
        Trust.NOTHING -> { _ -> false }
    }
    val stager = UpdateStager(http, { folder }, { currentJar }, "WaystoneWarps", trusted, maxBytes, "test",
        Duration.ofMillis(timeoutMillis))

    fun release(path: String = "/a.jar", size: Long, sha: String? = null, assetName: String = "WaystoneWarps-2.0.jar") =
        ReleaseInfo("v2.0", "2.0", "", listOf(ReleaseAsset(assetName, server.base + path, size, sha)))

    fun files(): List<String> = folder.list()?.sorted() ?: emptyList()

    override fun close() {
        server.close()
        otherServer?.close()
        folder.parentFile.deleteRecursively()
    }
}

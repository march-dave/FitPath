package fitpath.desktop

import java.nio.file.Files
import java.nio.file.Path

/** Mirrored top-left normalized coordinates and the fingertip gap in palm widths. */
data class HandPoints(val x: Double, val y: Double, val pinch: Double)
data class CameraSample(val status: String, val sequence: Long, val hands: List<HandPoints>)

/**
 * No video data crosses the JNI boundary. Camera access is opt-in. Call stop on
 * leaving hand mode and on window closure to release the native capture session.
 */
class HandCamera {
    private var handle = 0L

    private external fun nativeStart(): Long
    private external fun nativePoll(handle: Long): DoubleArray
    private external fun nativeStop(handle: Long)

    @Synchronized fun start() {
        if (handle == 0L && available) handle = nativeStart()
    }

    @Synchronized fun poll(): CameraSample {
        if (!available) return CameraSample("UNAVAILABLE", 0L, emptyList())
        val result = nativePoll(handle)
        val hands = List((result.size - 2) / 3) { i ->
            val j = i * 3 + 2
            HandPoints(result[j], result[j+1], result[j+2])
        }
        return CameraSample(STATES[result[0].toInt()], result[1].toLong(), hands)
    }

    @Synchronized fun stop() {
        if (handle != 0L) nativeStop(handle)
        handle = 0L
    }

    companion object {
        private val STATES = listOf("STARTING", "READY", "DENIED", "MISSING", "ERROR", "UNAVAILABLE")

        // Load only our bundled library or the exact development build path.
        // Resolving the library alone never requests access to a camera.
        val available: Boolean by lazy {
            if (!System.getProperty("os.name","").startsWith("Mac")) return@lazy false
            try {
                val lib = System.getProperty("fitpath.camera.path")?.let { Path.of(it) } ?: run {
                    val jar = Path.of(HandCamera::class.java.protectionDomain.codeSource.location.toURI())
                    jar.resolveSibling("libFitPathHands.dylib")
                }
                if (!Files.isRegularFile(lib)) return@lazy false
                System.load(lib.toAbsolutePath().toString())
                true
            } catch (_: LinkageError) {
                false
            } catch (_: Exception) {
                false
            }
        }
    }
}

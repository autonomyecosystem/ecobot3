package it.ecobot.controller

import android.net.Network
import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean

class RobotHttp(private val network: Network) {
    private fun connection(path: String): HttpURLConnection =
        (network.openConnection(URL("http://192.168.4.1$path")) as HttpURLConnection).apply {
            connectTimeout = 800
            readTimeout = 1200
            useCaches = false
            instanceFollowRedirects = false
            setRequestProperty("Connection", "close")
        }

    suspend fun get(path: String): Reply = withContext(Dispatchers.IO) {
        val start = SystemClock.elapsedRealtime()
        val connection = connection(path)
        try { response(connection, start) } finally { connection.disconnect() }
    }

    private fun response(connection: HttpURLConnection, start: Long): Reply {
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val body = stream?.use {
            val buffer = ByteArray(4097)
            var size = 0
            while(size < buffer.size) { val count = it.read(buffer, size, buffer.size - size); if(count < 0) break; size += count }
            check(size <= 4096) { "Risposta del robot troppo grande" }
            String(buffer, 0, size, Charsets.UTF_8)
        }.orEmpty()
        return Reply(code, body, SystemClock.elapsedRealtime() - start)
    }

    suspend fun upload(path: String, file: File, cancelled: AtomicBoolean, progress: (Int) -> Unit): Reply =
        withContext(Dispatchers.IO) {
            val start = SystemClock.elapsedRealtime()
            val connection = connection(path).apply {
                requestMethod = "POST"; doOutput = true; readTimeout = 5000
                setRequestProperty("Content-Type", "application/octet-stream")
                setFixedLengthStreamingMode(file.length())
            }
            try {
                connection.outputStream.use { output ->
                    file.inputStream().use { input ->
                        val buffer = ByteArray(4096); var sent = 0L
                        while (true) {
                            check(!cancelled.get()) { "Aggiornamento interrotto" }
                            check(SystemClock.elapsedRealtime() - start < 120_000) { "Tempo di aggiornamento scaduto" }
                            val count = input.read(buffer); if (count < 0) break
                            output.write(buffer, 0, count); sent += count
                            progress((sent * 100 / file.length()).toInt())
                        }
                    }
                }
                response(connection, start)
            } finally { connection.disconnect() }
        }
}

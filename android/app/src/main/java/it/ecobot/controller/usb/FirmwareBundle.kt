package it.ecobot.controller.usb

import android.content.res.AssetManager
import org.json.JSONObject
import java.security.MessageDigest
import java.util.Base64

data class RobotBoard(val id: String, val title: String, val detail: String)
val robotBoards = listOf(
    RobotBoard("d1mini_mx1919", "D1 mini · MX1919H", "Driver motori MX1919H"),
    RobotBoard("esp12e_l293d", "ESP-12E · L293D", "Driver motori L293D"),
    RobotBoard("d1mini_dual_pwm", "D1 mini · Dual PWM", "Driver con due ingressi PWM per motore")
)

class FirmwareBundle(private val assets: AssetManager) {
    fun image(board: String): ByteArray {
        require(robotBoards.any { it.id == board }) { "Seleziona la scheda del robot" }
        val catalog = JSONObject(assets.open("firmware/catalog.json").bufferedReader().use { it.readText() })
        check(catalog.getInt("schema") == 1 && catalog.getString("chip") == "ESP8266")
        val boards = catalog.getJSONArray("boards")
        val entry = (0 until boards.length()).map { boards.getJSONObject(it) }.single { it.getString("id") == board }
        check(entry.getString("file") == "$board.bin" && entry.getInt("offset") == 0)
        val bytes = assets.open("firmware/$board.bin").use { it.readBytes() }
        check(bytes.size == entry.getInt("bytes") && bytes.size <= catalog.getInt("flashBytes")) { "Firmware incluso incompleto" }
        check(Esp8266Flasher.hex(MessageDigest.getInstance("SHA-256").digest(bytes)) == entry.getString("sha256")) { "Firmware incluso corrotto" }
        return bytes
    }

    fun stub(): FlashStub {
        val raw = assets.open("usb/esp8266-stub.json").use { it.readBytes() }
        check(Esp8266Flasher.hex(MessageDigest.getInstance("SHA-256").digest(raw)) == "9ce821527ecb67224bf19cf78bef45a4de5b5f03ac08f100daf8de32499972e3") { "Verificatore USB corrotto" }
        val json = JSONObject(raw.toString(Charsets.UTF_8))
        return FlashStub(json.getLong("entry").toInt(), listOf("text", "data").map {
            StubSegment(json.getLong("${it}_start").toInt(), Base64.getDecoder().decode(json.getString(it)))
        })
    }
}

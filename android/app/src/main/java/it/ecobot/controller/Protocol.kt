package it.ecobot.controller

data class Reply(val code: Int, val body: String, val rttMs: Long = 0) {
    fun requireSuccess(): String {
        check(code in 200..299) { when (code) {
            423 -> "Controllo occupato o sessione scaduta"
            409 -> "Robot occupato: arresta e riprova"
            else -> "Richiesta rifiutata ($code): ${body.take(120)}"
        } }
        return body
    }
}

data class Ack(val state: String, val fields: Map<String, String>) {
    companion object {
        fun parse(text: String): Ack {
            val parts = text.split(';')
            return Ack(parts.first(), parts.drop(1).mapNotNull {
                val pair = it.split('=', limit = 2)
                if (pair.size == 2) pair[0] to pair[1] else null
            }.toMap())
        }
    }
}

/** Session generations keep late replies from restoring control after STOP. Main thread only. */
class ControlSession {
    var generation = 0L; private set
    var sid = ""; private set
    var sequence = 0; private set
    val owned get() = sid.isNotEmpty()
    fun invalidate() { generation++; sid = ""; sequence = 0 }
    fun acquire(reply: Reply, expectedGeneration: Long): Boolean {
        if (expectedGeneration != generation) return false
        val ack = Ack.parse(reply.requireSuccess())
        check(ack.state == "OK" && ack.fields["protocol"] == "2") { "Firmware incompatibile: aggiorna il robot" }
        val token = ack.fields["sid"].orEmpty()
        check(token.matches(Regex("[0-9a-fA-F]{8}")) && token != "00000000") { "Sessione non valida" }
        sid = token
        sequence = ack.fields["seq"]?.toIntOrNull()?.takeIf { it in 0..65535 } ?: error("Sequenza non valida")
        return true
    }
    fun next(): Int { check(owned); sequence = sequence % 65535 + 1; return sequence }
    fun accepts(reply: Reply, seq: Int, stop: Boolean, expectedGeneration: Long): Boolean {
        if (expectedGeneration != generation || !owned || reply.code != 200 || reply.rttMs > 900) return false
        val ack = Ack.parse(reply.body)
        return ack.state == (if (stop) "STOP" else "ACK") && ack.fields["seq"]?.toIntOrNull() == seq
    }
}

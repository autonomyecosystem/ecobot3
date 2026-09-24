package it.ecobot.controller.usb

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

interface SerialLink {
    fun read(buffer: ByteArray, timeoutMs: Int): Int
    fun write(data: ByteArray, timeoutMs: Int)
    fun dtr(value: Boolean)
    fun rts(value: Boolean)
    fun close()
}
data class StubSegment(val address: Int, val data: ByteArray)
data class FlashStub(val entry: Int, val segments: List<StubSegment>)

/** Native ESP8266 protocol implementation; no ESP32-only ROM opcodes or erase assumptions. */
class Esp8266Flasher(
    private val serial: SerialLink,
    private val cancelled: () -> Boolean = { false },
    private val status: (String,Int) -> Unit = { _,_ -> },
    private val pause: (Long) -> Unit = { Thread.sleep(it) }
) {
    private val input=ByteArray(4096)
    private var position=0
    private var count=0
    private var greetingReceived=false
    private class WrongChip : IllegalArgumentException("Scheda non compatibile: serve ESP8266")
    private fun checkpoint() { check(!cancelled()) { "Installazione interrotta: ricollega e ripeti il flash USB" } }
    private fun byte(deadline: Long): Int {
        while(System.nanoTime()<deadline) {
            checkpoint()
            if(position<count)return input[position++].toInt() and 255
            count=serial.read(input,100);position=0
        }
        error("Il robot non risponde via USB. Controlla cavo e modalità BOOT.")
    }
    private fun packet(timeoutMs: Int): ByteArray {
        val deadline=System.nanoTime()+timeoutMs*1_000_000L
        val result=ByteArrayOutputStream();var started=false;var escape=false
        while(true) {
            val value=byte(deadline)
            if(value==0xc0) {
                if(started && result.size()>0)return result.toByteArray()
                started=true;escape=false;continue
            }
            if(!started)continue
            if(escape) {
                check(value==0xdc || value==0xdd) { "Pacchetto USB corrotto" }
                result.write(if(value==0xdc)0xc0 else 0xdb);escape=false
            } else if(value==0xdb)escape=true else result.write(value)
            check(result.size()<=65543) { "Risposta USB troppo grande" }
        }
    }
    private data class Response(val value: Int,val data: ByteArray)
    private fun command(op: Int,data: ByteArray=byteArrayOf(),checksum: Int=0,timeout: Int=2000): Response {
        checkpoint()
        serial.write(slip(wordsHeader(op,data.size,checksum)+data),timeout)
        val deadline=System.nanoTime()+timeout*1_000_000L
        while(System.nanoTime()<deadline) {
            val response=packet(((deadline-System.nanoTime())/1_000_000).toInt().coerceAtLeast(1))
            // Some ESP8266 ROM revisions jump to the stub before sending MEM_END's ACK.
            if(op==0x06 && response.contentEquals("OHAI".toByteArray())) {
                greetingReceived=true
                return Response(0,byteArrayOf())
            }
            if(response.size<10 || response[0].toInt()!=1 || (response[1].toInt() and 255) != op)continue
            val length=(response[2].toInt() and 255) or ((response[3].toInt() and 255) shl 8)
            check(length>=2 && response.size==length+8) { "Lunghezza risposta USB non valida" }
            check(response[response.size-2].toInt()==0 && response.last().toInt()==0) {
                "Errore ESP8266 0x${(response.last().toInt() and 255).toString(16)} durante il comando 0x${op.toString(16)}"
            }
            return Response(ByteBuffer.wrap(response,4,4).order(ByteOrder.LITTLE_ENDIAN).int,response.copyOfRange(8,response.size-2))
        }
        error("Risposta USB scaduta")
    }
    private fun drain() {
        count=0;position=0
        val buffer=ByteArray(4096)
        repeat(8) { if(serial.read(buffer,30)<=0)return }
    }
    private fun readReg(address: Int)=command(0x0a,words(address)).value
    private fun writeReg(address: Int,value: Int) { command(0x09,words(address,value,-1,0)) }

    fun connect(manualBoot: Boolean=false) {
        status("Collegamento al bootloader ESP8266…",0)
        var failure: Exception?=null
        repeat(3) { attempt ->
            checkpoint()
            if(!manualBoot) {
                serial.dtr(false);serial.rts(true);pause(if(attempt==0)100 else 250)
                serial.dtr(true);serial.rts(false);pause(50);serial.dtr(false);pause(100)
            }
            repeat(3) {
                try {
                    drain()
                    command(0x08,byteArrayOf(7,7,0x12,0x20)+ByteArray(32){0x55},timeout=700)
                    drain()
                    if(readReg(0x60000078)!=0x00062000)throw WrongChip()
                    return
                } catch(e: Exception) { if(e is WrongChip || cancelled())throw e; failure=e }
            }
        }
        throw IllegalStateException("Bootloader non raggiungibile. Tieni premuto FLASH/BOOT, premi RESET, rilascia FLASH e riprova con BOOT manuale.",failure)
    }

    fun loadStub(stub: FlashStub) {
        status("Preparazione della verifica flash…",2)
        for(segment in stub.segments) {
            require(segment.data.isNotEmpty() && segment.data.size<=65536)
            val blocks=(segment.data.size+1023)/1024
            command(0x05,words(segment.data.size,blocks,1024,segment.address))
            for(index in 0 until blocks) {
                val bytes=segment.data.copyOfRange(index*1024,minOf((index+1)*1024,segment.data.size))
                command(0x07,words(bytes.size,index,0,0)+bytes,checksum(bytes))
            }
        }
        greetingReceived=false
        command(0x06,words(0,stub.entry))
        check(greetingReceived || packet(3000).contentEquals("OHAI".toByteArray())) { "Avvio del verificatore flash non riuscito" }
        command(0x0d,words(0))
    }

    fun flashCapacity(): Int {
        val base=0x60000200
        val usr=readReg(base+0x1c);val usr1=readReg(base+0x20);val usr2=readReg(base+0x24)
        val id: Int
        try {
            writeReg(base+0x20,23 shl 8)
            writeReg(base+0x1c,(1 shl 31) or (1 shl 28))
            writeReg(base+0x24,(7 shl 28) or 0x9f)
            writeReg(base+0x40,0);writeReg(base,1 shl 18)
            var complete=false
            for(attempt in 0 until 10) { if((readReg(base) and (1 shl 18))==0) { complete=true; break } }
            check(complete) { "Memoria flash non raggiungibile" }
            id=readReg(base+0x40)
        } finally { writeReg(base+0x1c,usr);writeReg(base+0x20,usr1);writeReg(base+0x24,usr2) }
        val exponent=(id ushr 16) and 255
        check((id and 255) !in listOf(0,255) && exponent in 22..24) { "ECOBOT-3 richiede una memoria flash da almeno 4 MB" }
        val capacity=1 shl exponent
        command(0x0b,words(0,capacity,65536,4096,256,65535))
        return capacity
    }

    fun flash(image: ByteArray,capacity: Int) {
        require(image.size>0x20020 && image.size<=capacity && (image[0].toInt() and 255)==0xe9) { "Immagine di installazione non valida" }
        val blocks=(image.size+1023)/1024
        status("Scrittura firmware. Mantieni collegato il cavo USB.",5)
        // Stub manages sector erasing; never send the ESP32 ROM erase calculation to ESP8266.
        command(0x02,words(image.size,blocks,1024,0),timeout=30000)
        for(index in 0 until blocks) {
            checkpoint()
            val block=ByteArray(1024){0xff.toByte()}
            image.copyInto(block,0,index*1024,minOf((index+1)*1024,image.size))
            command(0x03,words(1024,index,0,0)+block,checksum(block),5000)
            status("Scrittura firmware…",5+index*85/blocks)
        }
        status("Verifica dei dati scritti…",92)
        val digest=command(0x13,words(0,image.size,0,0),timeout=30000).data
        val expected=MessageDigest.getInstance("MD5").digest(image)
        check(digest.contentEquals(expected) || digest.toString(Charsets.US_ASCII).equals(hex(expected),ignoreCase=true)) {
            "La verifica della flash è fallita. Non avvio il robot: ripeti l’installazione USB."
        }
        command(0x04,words(1))
        serial.dtr(false);serial.rts(true);pause(100);serial.rts(false)
        status("Firmware installato e verificato. Riavvia il robot se necessario e passa alla guida.",100)
    }

    companion object {
        fun words(vararg values: Int): ByteArray = ByteBuffer.allocate(values.size*4).order(ByteOrder.LITTLE_ENDIAN).apply { values.forEach{putInt(it)} }.array()
        private fun wordsHeader(op: Int,size: Int,checksum: Int)=ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).put(0).put(op.toByte()).putShort(size.toShort()).putInt(checksum).array()
        fun checksum(data: ByteArray)=data.fold(0xef){sum,byte->sum xor (byte.toInt() and 255)}
        fun hex(data: ByteArray)=data.joinToString(""){"%02x".format(it.toInt() and 255)}
        fun slip(data: ByteArray): ByteArray {
            val output=ByteArrayOutputStream();output.write(0xc0)
            data.forEach { byte -> when(val n=byte.toInt() and 255) {0xc0->{output.write(0xdb);output.write(0xdc)};0xdb->{output.write(0xdb);output.write(0xdd)};else->output.write(n)} }
            output.write(0xc0);return output.toByteArray()
        }
    }
}

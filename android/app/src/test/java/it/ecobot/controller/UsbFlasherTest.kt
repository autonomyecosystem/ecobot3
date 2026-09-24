package it.ecobot.controller

import it.ecobot.controller.usb.*
import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.ArrayDeque

/** A serial peer, including fragmented reads, escaping, register replies and flash contents. */
class UsbFlasherTest {
    private class Peer(val wrongChip: Boolean = false, val badDigest: Boolean = false,
                       val smallFlash: Boolean = false, val missingMemAck: Boolean = false) : SerialLink {
        val input = ArrayDeque<Byte>()
        val ops = mutableListOf<Int>()
        var flash = byteArrayOf()
        var imageSize = 0
        var disconnected = false
        var failData = false
        var bootResets = 0
        override fun read(buffer: ByteArray, timeoutMs: Int): Int {
            check(!disconnected) { "USB scollegata" }
            var n = 0
            while (n < minOf(7,buffer.size) && input.isNotEmpty()) buffer[n++] = input.removeFirst()
            return n
        }
        private fun number(data: ByteArray, offset: Int = 0) = ByteBuffer.wrap(data,offset,4).order(ByteOrder.LITTLE_ENDIAN).int
        private fun enqueue(bytes: ByteArray) { Esp8266Flasher.slip(bytes).forEach(input::addLast) }
        override fun write(data: ByteArray, timeoutMs: Int) {
            val plain = mutableListOf<Byte>(); var escape = false
            data.drop(1).dropLast(1).forEach { b ->
                if(escape) { plain.add(if((b.toInt() and 255)==0xdc) 0xc0.toByte() else 0xdb.toByte()); escape=false }
                else if((b.toInt() and 255)==0xdb)escape=true else plain.add(b)
            }
            val packet = plain.toByteArray()
            val op = packet[1].toInt() and 255
            val payload = packet.copyOfRange(8,packet.size)
            ops.add(op)
            var value = 0
            var reply = byteArrayOf()
            when(op) {
                0x0a -> value = when(number(payload)) {
                    0x60000078 -> if(wrongChip) 0x00f01d83 else 0x00062000
                    0x60000240 -> if(smallFlash) 0x1440ef else 0x1640ef
                    else -> 0
                }
                0x07,0x03 -> {
                    val body = payload.copyOfRange(16,payload.size)
                    assertEquals(Esp8266Flasher.checksum(body),number(packet,4))
                    if(op==0x03) {
                        if(failData) { disconnected=true; error("USB scollegata") }
                        body.copyInto(flash,number(payload,4)*1024)
                    }
                }
                0x02 -> { imageSize=number(payload); flash=ByteArray(number(payload,4)*1024) }
                0x13 -> {
                    assertEquals(imageSize,number(payload,4))
                    reply=MessageDigest.getInstance("MD5").digest(flash.copyOf(imageSize))
                    if(badDigest)reply[0]=(reply[0].toInt() xor 1).toByte()
                }
            }
            if(op!=0x06 || !missingMemAck) {
                enqueue(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).put(1).put(op.toByte())
                    .putShort((reply.size+2).toShort()).putInt(value).array()+reply+byteArrayOf(0,0))
            }
            if(op==0x06)enqueue("OHAI".toByteArray())
        }
        override fun dtr(value: Boolean) {}
        override fun rts(value: Boolean) { if(value) bootResets++ }
        override fun close() {}
    }
    private val stub = FlashStub(0x40100000,listOf(StubSegment(0x40100000,ByteArray(1031){it.toByte()})))
    private val image = ByteArray(0x20451){ (it % 256).toByte() }.apply { this[0]=0xe9.toByte() }
    private fun ready(peer: Peer, cancelled: ()->Boolean = {false}): Esp8266Flasher =
        Esp8266Flasher(peer,cancelled,pause={}).also { it.connect(true); it.loadStub(stub) }

    @Test fun completeInstallationVerifiesActualWrittenBytesBeforeReboot() {
        val peer=Peer(); val flasher=ready(peer)
        flasher.flash(image,flasher.flashCapacity())
        assertArrayEquals(image,peer.flash.copyOf(image.size))
        assertTrue(peer.flash.drop(image.size).all { it==0xff.toByte() })
        assertTrue(peer.ops.indexOf(0x13)<peer.ops.indexOf(0x04))
        assertEquals(1,peer.bootResets)
    }
    @Test fun acceptsStubGreetingWhenRomSkipsMemEndAck() { ready(Peer(missingMemAck=true)) }
    @Test fun wrongChipRejectedBeforeAnyRamOrFlashWrite() {
        val peer=Peer(wrongChip=true)
        assertThrows(IllegalArgumentException::class.java) { ready(peer) }
        assertFalse(peer.ops.contains(0x05)); assertFalse(peer.ops.contains(0x02))
    }
    @Test fun insufficientFlashRejectedBeforeErase() {
        val peer=Peer(smallFlash=true); val flasher=ready(peer)
        assertThrows(IllegalStateException::class.java) { flasher.flashCapacity() }
        assertFalse(peer.ops.contains(0x02))
    }
    @Test fun digestMismatchNeverRebootsIntoUnverifiedImage() {
        val peer=Peer(badDigest=true); val flasher=ready(peer)
        assertThrows(IllegalStateException::class.java) { flasher.flash(image,flasher.flashCapacity()) }
        assertFalse(peer.ops.contains(0x04)); assertEquals(0,peer.bootResets)
    }
    @Test fun cableRemovalFailsWithoutSuccessOrReboot() {
        val peer=Peer(); val flasher=ready(peer); peer.failData=true
        assertThrows(IllegalStateException::class.java) { flasher.flash(image,flasher.flashCapacity()) }
        assertFalse(peer.ops.contains(0x13)); assertEquals(0,peer.bootResets)
    }
    @Test fun cancellationBeforeWriteDoesNotErase() {
        val peer=Peer(); var cancelled=false; val flasher=ready(peer){cancelled}
        val capacity=flasher.flashCapacity();cancelled=true
        assertThrows(IllegalStateException::class.java) { flasher.flash(image,capacity) }
        assertFalse(peer.ops.contains(0x02)); assertEquals(0,peer.bootResets)
    }
}

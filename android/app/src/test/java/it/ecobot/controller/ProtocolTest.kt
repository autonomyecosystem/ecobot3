package it.ecobot.controller

import org.junit.Assert.*
import org.junit.Test

class ProtocolTest {
    private fun claim(seq: Int=0)=Reply(200,"OK;sid=12345678;seq=$seq;protocol=2")
    @Test fun staleReplyCannotRestoreSessionAfterStop() {
        val session=ControlSession();val old=session.generation;session.invalidate()
        assertFalse(session.acquire(claim(),old));assertFalse(session.owned)
    }
    @Test fun checksSequenceStateStatusAndLatency() {
        val session=ControlSession();session.acquire(claim(),session.generation);val seq=session.next()
        assertTrue(session.accepts(Reply(200,"ACK;seq=1",25),seq,false,session.generation))
        for(reply in listOf(Reply(500,"ACK;seq=1"),Reply(200,"ACK;seq=2"),Reply(200,"STOP;seq=1"),Reply(200,"ACK;seq=1",1000)))
            assertFalse(session.accepts(reply,seq,false,session.generation))
        assertTrue(session.accepts(Reply(200,"STOP;seq=1"),seq,true,session.generation))
        val generation=session.generation;session.invalidate()
        assertFalse(session.accepts(Reply(200,"ACK;seq=1"),seq,false,generation))
    }
    @Test fun wrapsSequenceWithoutZero() {
        val session=ControlSession();session.acquire(claim(65535),session.generation)
        assertEquals(1,session.next());assertEquals(2,session.next())
    }
    @Test(expected=IllegalStateException::class) fun rejectsOldFirmware() {
        ControlSession().acquire(Reply(200,"OK"),0)
    }
    @Test(expected=IllegalStateException::class) fun rejectsLockConflict() {
        ControlSession().acquire(Reply(423,"LOCKED"),0)
    }
}

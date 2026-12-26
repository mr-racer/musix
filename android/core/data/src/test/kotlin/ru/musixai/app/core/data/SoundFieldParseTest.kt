package ru.musixai.app.core.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class SoundFieldParseTest {
    @Test fun `the packed field reads back, whatever the names and the bytes hold`() {
        val head = """{"fps":20,"n":2,"parts":[{"k":"snare","key":"perc","label":"ударные","sure":false,"y":0.4,"zones":[0,0,1,0,0],"since":0.5,"lanes":[[0,1.5],[3,9.25]],"hits":[[0.5,1]]}]}"""
        val light = byteArrayOf(10, 0xFF.toByte(), 0, 0, 0, 0, 0x80.toByte(), 10, 0, 0, 0, 0)
        val f = SoundRepository.parseField(head.toByteArray() + 10.toByte() + light)
        val p = f.parts.single()
        assertEquals("ударные", p.label)
        assertEquals(false, p.sure)
        assertArrayEquals(floatArrayOf(0f, 1.5f, 3f, 9.25f), p.lanes, 0f)
        assertArrayEquals(floatArrayOf(0.5f, 1f), p.hits, 0f)
        assertEquals(20, f.fps)
        assertEquals(1f, f.at(0, 0, 1), 0f)
        assertEquals(128 / 255f, f.at(0, 3, 0), 0.0001f)
    }
}

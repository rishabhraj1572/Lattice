package app.lattice.data

import java.io.ByteArrayInputStream
import org.junit.Assert.*
import org.junit.Test

class BoundedInputTest {
    @Test fun emptyAndShortInputs() {
        assertArrayEquals(byteArrayOf(),ByteArrayInputStream(byteArrayOf()).readBounded(9))
        assertArrayEquals(byteArrayOf(1,2),ByteArrayInputStream(byteArrayOf(1,2)).readBounded(9))
    }
    @Test fun stopsAtLimitWithoutConsumingRemainder() {
        val stream = ByteArrayInputStream(byteArrayOf(1,2,3,4))
        assertArrayEquals(byteArrayOf(1,2,3),stream.readBounded(3))
        assertEquals(4,stream.read())
    }
    @Test fun toleratesShortAndZeroLengthReads() {
        val stream = object: ByteArrayInputStream(byteArrayOf(1,2,3)) {
            var first = true
            override fun read(buffer: ByteArray,offset: Int,length: Int): Int {
                if(first) { first = false; return 0 }
                return super.read(buffer,offset,minOf(length,1))
            }
        }
        assertArrayEquals(byteArrayOf(1,2,3),stream.readBounded(8))
    }
    @Test fun zeroLimitDoesNotRead() {
        val stream = ByteArrayInputStream(byteArrayOf(1))
        assertArrayEquals(byteArrayOf(),stream.readBounded(0))
        assertEquals(1,stream.available())
    }
    @Test(expected = IllegalArgumentException::class)
    fun rejectsNegativeLimit() { ByteArrayInputStream(byteArrayOf()).readBounded(-1) }
}

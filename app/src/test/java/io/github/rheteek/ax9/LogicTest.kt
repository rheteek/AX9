package io.github.rheteek.ax9

import org.junit.Test
import org.junit.Assert.*

class LogicTest {
    @Test fun phoneFormats() {
        assertEquals("+12025550123", phone("+1 (202) 555-0123"))
        assertEquals(numberKey("+1 202 555 0123"),numberKey("+12025550123"))
        listOf("123", "0044123456789", "+000000000", "+1abc234567890").forEach {
            assertTrue(runCatching{ phone(it) }.isFailure)
        }
    }
    @Test fun releasesAreMonotonic(){
        assertTrue(newer("v1.10.0","1.9.0"))
        assertTrue(newer("v2.0.0","1.9.5"))
        assertFalse(newer("v1.0.0","1.0.0"))
        assertFalse(newer("1.8.5","1.9.0"))
    }
    @Test fun fallbackAvatar() {
        assertEquals("AB",label("  Ada   Bell  Chen"))
        assertEquals("A",label("Ada"))
    }
}

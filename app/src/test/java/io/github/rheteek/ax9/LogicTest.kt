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
    @Test fun handlesAreCanonical() {
        assertEquals("lyra_22",cleanHandle(" @Lyra_22 "))
        listOf("12bob","a","a b","/boo","x.com","@bad#id","x".repeat(26)).forEach{
            assertTrue(runCatching{cleanHandle(it)}.isFailure)
        }
    }
    @Test fun drawingsPreserveCoordinatesAndRejectBadData(){
        val pts=listOf(androidx.compose.ui.geometry.Offset(.3f,-.73f),androidx.compose.ui.geometry.Offset(.93f,1.2f))
        val ink=Drawing("id-1",listOf(Mark(3,2,pts)))
        val decoded=Drawing.decode(ink.encode())!!
        assertEquals(ink.anchor,decoded.anchor)
        assertEquals(3,decoded.lines.single().hue)
        assertEquals(2,decoded.lines.single().weight)
        pts.zip(decoded.lines.single().points).forEach{(a,b)->assertTrue((a-b).getDistance()<.001f)}
        assertNull(Drawing.decode("broken"))
        assertNull(Drawing.decode("a".repeat(48001)))
        assertNull(Drawing.decode(ink.encode().take(8)))
    }
    @Test fun fallbackAvatar() {
        assertEquals("AB",label("  Ada   Bell  Chen"))
        assertEquals("A",label("Ada"))
    }
}

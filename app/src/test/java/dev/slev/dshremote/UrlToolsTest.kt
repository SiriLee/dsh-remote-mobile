package dev.slev.dshremote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlToolsTest {

    @Test
    fun `shorthand host and port becomes http base`() {
        val target = UrlTools.parseInput("192.168.1.108:8080")
        assertEquals("http://192.168.1.108:8080/", target?.baseUrl)
        assertEquals("http://192.168.1.108:8080/", target?.openUrl)
    }

    @Test
    fun `shorthand without port uses dsh default port`() {
        val target = UrlTools.parseInput("192.168.1.108")
        assertEquals("http://192.168.1.108:3080/", target?.baseUrl)
    }

    @Test
    fun `explicit https url keeps its own default port`() {
        val target = UrlTools.parseInput("https://example.com")
        assertEquals("https://example.com/", target?.baseUrl)
        assertEquals("https://example.com/", target?.openUrl)
    }

    @Test
    fun `token link preserves query and fragment while base strips them`() {
        val target = UrlTools.parseInput("http://192.168.1.108:8080/?token=abc#frag")
        assertEquals("http://192.168.1.108:8080/", target?.baseUrl)
        assertEquals("http://192.168.1.108:8080/?token=abc#frag", target?.openUrl)
    }

    @Test
    fun `shorthand login link preserves query and fragment`() {
        val target = UrlTools.parseInput("192.168.1.108:8080/?login=qr#secret")
        assertEquals("http://192.168.1.108:8080/", target?.baseUrl)
        assertEquals("http://192.168.1.108:8080/?login=qr#secret", target?.openUrl)
    }

    @Test
    fun `path prefix is kept as base root`() {
        val target = UrlTools.parseInput("http://example.com/dsh/?token=x")
        assertEquals("http://example.com/dsh/", target?.baseUrl)
        assertEquals("http://example.com/dsh/?token=x", target?.openUrl)
    }

    @Test
    fun `path without trailing slash is treated as base`() {
        val target = UrlTools.parseInput("http://example.com/dsh")
        assertEquals("http://example.com/dsh/", target?.baseUrl)
        assertEquals("http://example.com/dsh", target?.openUrl)
    }

    @Test
    fun `default ports are normalized away`() {
        assertEquals("http://example.com/", UrlTools.parseInput("http://example.com:80/")?.baseUrl)
        assertEquals("https://example.com/", UrlTools.parseInput("https://example.com:443/")?.baseUrl)
    }

    @Test
    fun `ipv6 authority keeps brackets`() {
        val target = UrlTools.parseInput("[::1]:3080")
        assertEquals("http://[::1]:3080/", target?.baseUrl)
    }

    @Test
    fun `invalid or unsupported input is rejected`() {
        assertNull(UrlTools.parseInput(""))
        assertNull(UrlTools.parseInput("   "))
        assertNull(UrlTools.parseInput("ftp://example.com"))
        assertNull(UrlTools.parseInput("javascript:alert(1)"))
        assertNull(UrlTools.parseInput("192.168.1.108:abc"))
        assertNull(UrlTools.parseInput("http://user:pass@example.com/"))
        assertNull(UrlTools.parseInput("http://example.com/a b"))
    }

    @Test
    fun `scanned url requires a scheme`() {
        assertNull(UrlTools.parseScannedUrl("192.168.1.108:8080"))
        val target = UrlTools.parseScannedUrl("http://192.168.1.108:8080/?login=qr#secret")
        assertEquals("http://192.168.1.108:8080/", target?.baseUrl)
        assertEquals("http://192.168.1.108:8080/?login=qr#secret", target?.openUrl)
    }

    @Test
    fun `same origin ignores path but compares scheme host and port`() {
        assertTrue(UrlTools.isSameOrigin("http://host:8080/", "http://host:8080/session/1"))
        assertTrue(UrlTools.isSameOrigin("http://host/", "http://host:80/a"))
        assertTrue(UrlTools.isSameOrigin("http://HOST:8080/", "http://host:8080/"))
        assertFalse(UrlTools.isSameOrigin("http://host:8080/", "https://host:8080/"))
        assertFalse(UrlTools.isSameOrigin("http://host:8080/", "http://host:8081/"))
        assertFalse(UrlTools.isSameOrigin("http://host:8080/", "http://other:8080/"))
    }

    @Test
    fun `display host removes scheme and trailing slash`() {
        assertEquals("192.168.1.108:8080", UrlTools.displayHost("http://192.168.1.108:8080/"))
        assertEquals("example.com", UrlTools.displayHost("https://example.com/"))
        assertEquals("example.com:8080/dsh", UrlTools.displayHost("http://example.com:8080/dsh/"))
    }

    @Test
    fun `http url detection rejects other schemes`() {
        assertTrue(UrlTools.isHttpUrl("http://host/"))
        assertTrue(UrlTools.isHttpUrl("https://host/path"))
        assertFalse(UrlTools.isHttpUrl("about:blank"))
        assertFalse(UrlTools.isHttpUrl("javascript:alert(1)"))
    }

    @Test
    fun `origin follows browser serialization`() {
        assertEquals("http://192.168.1.108:8080", UrlTools.origin("http://192.168.1.108:8080/"))
        assertEquals("http://example.com", UrlTools.origin("http://example.com/"))
        assertEquals("https://example.com", UrlTools.origin("https://example.com:443/dsh/"))
        assertEquals("http://[::1]:8080", UrlTools.origin("http://[::1]:8080/"))
        assertNull(UrlTools.origin("about:blank"))
    }
}

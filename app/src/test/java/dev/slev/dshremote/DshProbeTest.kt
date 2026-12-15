package dev.slev.dshremote

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DshProbeTest {

    @Test
    fun `accepts the shipped dsh manifest`() {
        val manifest = """
            {
              "name": "DeepSeek Harness",
              "short_name": "DSH",
              "start_url": "./",
              "display": "standalone"
            }
        """.trimIndent()
        assertTrue(DshProbe.isDshManifest(manifest))
    }

    @Test
    fun `accepts a manifest identified by short name`() {
        assertTrue(DshProbe.isDshManifest("""{"short_name":"DSH"}"""))
    }

    @Test
    fun `rejects the spa index and other manifests`() {
        assertFalse(DshProbe.isDshManifest("<!doctype html><html></html>"))
        assertFalse(DshProbe.isDshManifest("""{"name":"Another App","short_name":"Other"}"""))
        assertFalse(DshProbe.isDshManifest(""))
    }
}

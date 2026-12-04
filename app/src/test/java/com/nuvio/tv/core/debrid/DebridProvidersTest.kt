package com.nuvio.tv.core.debrid

import com.nuvio.tv.domain.model.DebridSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DebridProvidersTest {
    @Test
    fun `configured services only include visible providers`() {
        val settings = DebridSettings(
            enabled = true,
            torboxApiKey = "tb",
            realDebridApiKey = "rd"
        )

        val services = DebridProviders.configuredServices(settings)

        assertEquals(listOf(DebridProviders.Torbox, DebridProviders.RealDebrid), services.map { it.provider })
        assertTrue(DebridProviders.isVisible(DebridProviders.TORBOX_ID))
        assertTrue(DebridProviders.isVisible(DebridProviders.REAL_DEBRID_ID))
    }
    @Test
    fun `cloud only accounts do not become preferred stream resolvers`() {
        val settings = DebridSettings(allDebridApiKey = "ad", putIoApiKey = "pi",
            easyDebridApiKey = "ed", preferredResolverProviderId = DebridProviders.PUT_IO_ID)
        assertEquals(DebridProviders.EasyDebrid, DebridProviders.preferredResolverService(settings)?.provider)
        assertEquals(listOf("EasyDebrid Instant"), DebridProviders.configuredSourceNames(settings))
        assertTrue(settings.hasCloudLibraryProvider)
        assertFalse(DebridProviders.PutIo.supports(DebridProviderCapability.ClientResolve))
    }
}

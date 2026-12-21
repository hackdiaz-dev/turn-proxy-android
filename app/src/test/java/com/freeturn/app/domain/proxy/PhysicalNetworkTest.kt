package com.freeturn.app.domain.proxy

import com.freeturn.app.data.config.Provider
import org.junit.Assert.assertEquals
import org.junit.Test

class PhysicalNetworkTest {
    @Test
    fun `cellular selects relay`() {
        assertEquals(Provider.RELAY, automaticProviderForTransports(wifi = false, cellular = true))
    }

    @Test
    fun `wifi selects direct even if cellular is also available`() {
        assertEquals(Provider.DIRECT, automaticProviderForTransports(wifi = true, cellular = true))
    }

    @Test
    fun `other or unavailable network defaults to direct`() {
        assertEquals(Provider.DIRECT, automaticProviderForTransports(wifi = false, cellular = false))
    }
}

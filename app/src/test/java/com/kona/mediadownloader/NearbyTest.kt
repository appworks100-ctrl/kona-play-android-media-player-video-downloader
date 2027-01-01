package com.kona.mediadownloader

import com.kona.mediadownloader.nearby.Dlna
import com.kona.mediadownloader.nearby.MediaServer
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NearbyTest {
    private fun xml(control: String) = """<?xml version="1.0"?><root xmlns="urn:schemas-upnp-org:device-1-0"><device>
        <friendlyName>Living &amp; TV</friendlyName><manufacturer>Samsung</manufacturer><modelName>Q70</modelName><UDN>uuid:1</UDN><serviceList>
        <service><serviceType>urn:schemas-upnp-org:service:RenderingControl:1</serviceType><controlURL>/rc</controlURL></service>
        <service><serviceType>urn:schemas-upnp-org:service:AVTransport:1</serviceType><controlURL>$control</controlURL></service>
        </serviceList></device></root>"""

    @Test fun deviceDescription() {
        val at = "http://192.168.1.9:9197/dmr".toHttpUrl()
        val d = Dlna.parse(xml("upnp/av"), at)!!
        assertEquals("Living & TV", d.name)
        assertEquals("http://192.168.1.9:9197/upnp/av", d.transport.toString())
        assertEquals("http://192.168.1.9:9197/rc", d.volume.toString())
        // A description may not send commands to another host.
        assertNull(Dlna.parse(xml("http://10.0.0.1/av"), at))
    }

    @Test fun clock() {
        assertEquals("01:02:03", Dlna.clock(3_723_400))
        assertEquals(3_723_000L, Dlna.millis("1:02:03.400"))
        assertEquals(0L, Dlna.millis("NOT_IMPLEMENTED"))
    }

    @Test fun ranges() {
        assertEquals(0L..99L, MediaServer.parseRange("bytes=0-", 100))
        assertEquals(10L..19L, MediaServer.parseRange("bytes=10-19", 100))
        assertEquals(90L..99L, MediaServer.parseRange("bytes=-10", 100))
        assertEquals(50L..99L, MediaServer.parseRange("bytes=50-500", 100))
        assertNull(MediaServer.parseRange("bytes=100-", 100))
    }
}

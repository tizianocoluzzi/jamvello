package com.jamvello.data.remote

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ServerAddressTest {
    private fun parsed(text: String) = ServerAddress.parse(text)?.toString()

    @Test
    fun fillsInWhatIsMissing() {
        assertEquals("http://192.168.1.20:8000", parsed(" 192.168.1.20 "))
        assertEquals("http://my-pc:9000", parsed("my-pc:9000"))
        assertEquals("http://192.168.1.20:8000", parsed("http://192.168.1.20:8000/api/v1/"))
        assertEquals("https://api.example.com:443", parsed("https://api.example.com"))
    }

    @Test
    fun aSavedAddressReadsBackTheSame() {
        for (text in listOf("10.0.0.2", "https://api.example.com", "http://127.0.0.1:81")) {
            val address = ServerAddress.parse(text)!!
            assertEquals(address, ServerAddress.parse(address.toString()))
        }
    }

    @Test
    fun rejectsWhatIsNotAnAddress() {
        for (text in listOf("", "   ", "my pc", "ftp://host", "http://", "host:99999", "host/other", "http://a:b@host")) {
            assertNull(ServerAddress.parse(text), text)
        }
    }

    @Test
    fun knowsWhichAddressesNeedLocalNetworkAccess() {
        for (text in listOf("192.168.1.20", "10.0.2.2", "172.16.0.5", "my-pc", "my-pc.local")) {
            assertTrue(ServerAddress.parse(text)!!.isOnLocalNetwork, text)
        }
        for (text in listOf("127.0.0.1", "localhost", "8.8.8.8", "172.32.0.1", "https://api.example.com")) {
            assertFalse(ServerAddress.parse(text)!!.isOnLocalNetwork, text)
        }
    }
}

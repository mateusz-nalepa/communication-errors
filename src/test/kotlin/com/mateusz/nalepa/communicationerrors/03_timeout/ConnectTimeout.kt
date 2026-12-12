package com.mateusz.nalepa.communicationerrors.`03_timeout`

import com.mateusz.nalepa.communicationerrors.BaseTest
import com.mateusz.nalepa.communicationerrors.infrastructure.`03_timeout`.RestClient_Timeout_Example
import com.mateusz.nalepa.communicationerrors.wiremock.WireMockRunner
import io.kotest.matchers.string.shouldContain
import org.apache.hc.client5.http.HttpHostConnectException
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.test.context.TestPropertySource
import org.springframework.web.client.ResourceAccessException

@TestPropertySource(properties = ["offer-store.base-url=http://localhost:" + WireMockRunner.wireMockPort])
class ConnectTimeout : BaseTest() {

    @Autowired
    lateinit var timeoutExample: RestClient_Timeout_Example

    @Test
    // in normal world, it can last a moment before returning an error
    fun `connection error`() {
        // when
        val resourceAccessException =
            assertThrows<ResourceAccessException> {
                // There is no server which accepts connections
                timeoutExample.fetchOffersWithConnectTimeout()
            }

        // then
        val socketTimeoutException = resourceAccessException.rootCause as HttpHostConnectException
        socketTimeoutException.message shouldContain "Connection refused"
    }

}

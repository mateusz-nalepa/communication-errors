package com.mateusz.nalepa.communicationerrors.`03_timeout`

import com.github.tomakehurst.wiremock.client.WireMock.*
import com.mateusz.nalepa.communicationerrors.BaseTest
import com.mateusz.nalepa.communicationerrors.infrastructure.`03_timeout`.RestClient_Timeout_Example
import com.mateusz.nalepa.communicationerrors.wiremock.WireMockRunner
import io.kotest.matchers.comparables.shouldBeGreaterThan
import io.kotest.matchers.comparables.shouldBeLessThan
import io.kotest.matchers.longs.shouldBeGreaterThanOrEqual
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.test.context.TestPropertySource
import org.springframework.web.client.ResourceAccessException
import java.net.SocketTimeoutException
import java.time.Duration
import java.time.Duration.ofSeconds

@TestPropertySource(properties = ["offer-store.base-url=http://localhost:" + WireMockRunner.wireMockPort])
class ReadSocketTimeout : BaseTest() {

    @Autowired
    lateinit var timeoutExample: RestClient_Timeout_Example

    @Test
    fun `read timeout disabled - slow response succeeds`() {
        // given
        WireMockRunner.start()
        val delayForWireMockStubSeconds = 5L

        // and stub
        WireMockRunner.wireMockServer.stubFor(
            get(urlEqualTo("/offers"))
                .willReturn(
                    aResponse().withFixedDelay(ofSeconds(delayForWireMockStubSeconds).toMillis().toInt())
                )
        )
        // when
        val measureStart = System.currentTimeMillis()

        timeoutExample.fetchOffersWithoutReadTimeout()

        // then
        val duration = Duration.ofMillis(System.currentTimeMillis() - measureStart)
        println("Duration is: $duration ms")

        duration shouldBeGreaterThan ofSeconds(delayForWireMockStubSeconds)
    }

    @Test
    fun `read timeout specified - there is warmup present before real tests`() {
        // given
        WireMockRunner.start()
        val givenReadTimeoutMillis = 100
        val delayForWireMockStubMillis = 500

        // and stub
        WireMockRunner.wireMockServer.stubFor(
            get(urlEqualTo("/offers"))
                .willReturn(
                    aResponse().withFixedDelay(delayForWireMockStubMillis)
                )
        )

        // start warmup
        assertThrows<ResourceAccessException> {
            timeoutExample.fetchOffersWithReadTimeout()
        }
        println("WARMUP DONE")

        // when
        val measureStart = System.currentTimeMillis()

        val resourceAccessException =
            assertThrows<ResourceAccessException> {
                timeoutExample.fetchOffersWithReadTimeout()
            }

        val socketTimeoutException = resourceAccessException.rootCause as SocketTimeoutException
        socketTimeoutException.message shouldBe "Read timed out"

        val duration = System.currentTimeMillis() - measureStart
        duration shouldBeGreaterThanOrEqual givenReadTimeoutMillis.toLong()
        duration shouldBeLessThan delayForWireMockStubMillis.toLong()
        println("Duration is: $duration ms")
    }

    @Test
    // first request is usually always slower due to warmup
    fun `read timeout specified - there is no warmup present before real tests`() {
        // given
        WireMockRunner.start()
        val givenReadTimeoutMillis = 100

        // and stub
        WireMockRunner.wireMockServer.stubFor(
            get(urlEqualTo("/offers"))
                .willReturn(
                    aResponse().withFixedDelay(500)
                )
        )

        // when
        val measureStart = System.currentTimeMillis()

        val resourceAccessException =
            assertThrows<ResourceAccessException> {
                timeoutExample.fetchOffersWithReadTimeoutWithoutWarmup()
            }

        val socketTimeoutException = resourceAccessException.rootCause as SocketTimeoutException
        socketTimeoutException.message shouldBe "Read timed out"

        val duration = System.currentTimeMillis() - measureStart
        duration shouldBeGreaterThanOrEqual givenReadTimeoutMillis.toLong()
        println("Duration is: $duration ms")
    }

}

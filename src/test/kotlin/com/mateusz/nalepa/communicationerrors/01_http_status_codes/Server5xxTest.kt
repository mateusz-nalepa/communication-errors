package com.mateusz.nalepa.communicationerrors.`01_http_status_codes`

import com.github.tomakehurst.wiremock.client.WireMock.*
import com.mateusz.nalepa.communicationerrors.BaseTest
import com.mateusz.nalepa.communicationerrors.infrastructure.`01_http_status_codes`.RestClient_HttpStatusCodes_Examples
import com.mateusz.nalepa.communicationerrors.wiremock.WireMockRunner
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.test.context.TestPropertySource
import org.springframework.web.client.HttpServerErrorException

@TestPropertySource(properties = ["offer-store.base-url=http://localhost:" + WireMockRunner.wireMockPort])
class Server5xxTest @Autowired constructor(
    private val offerStoreClient: RestClient_HttpStatusCodes_Examples,
) : BaseTest() {

    @Test
    fun `expects 500, when offer-store fails`() {
        // given
        WireMockRunner.start()
        val error = """{"message":"Offer-store failed"}"""
        WireMockRunner.wireMockServer.stubFor(
            get(urlEqualTo("/offers"))
                .willReturn(
                    aResponse()
                        .withStatus(500)
                        .withHeader("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                        .withHeader("Connection", "close")
                        .withBody(error)
                )
        )

        // when
        val exception = assertThrows<HttpServerErrorException> {
            offerStoreClient.fetchOffers()
        }

        // then
        exception.statusCode shouldBe HttpStatus.INTERNAL_SERVER_ERROR
        exception.responseBodyAsString shouldBe error
        WireMockRunner.wireMockServer.verify(
            1,
            getRequestedFor(urlEqualTo("/offers")).withHeader("Accept", equalTo("application/json"))
        )
    }

}

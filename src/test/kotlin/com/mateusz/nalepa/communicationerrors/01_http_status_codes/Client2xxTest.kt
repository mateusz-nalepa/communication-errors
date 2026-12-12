package com.mateusz.nalepa.communicationerrors.`01_http_status_codes`

import com.github.tomakehurst.wiremock.client.WireMock.*
import com.mateusz.nalepa.communicationerrors.BaseTest
import com.mateusz.nalepa.communicationerrors.infrastructure.`01_http_status_codes`.RestClient_HttpStatusCodes_Examples
import com.mateusz.nalepa.communicationerrors.wiremock.WireMockRunner
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.test.context.TestPropertySource

@TestPropertySource(properties = ["offer-store.base-url=http://localhost:" + WireMockRunner.wireMockPort])
class Client2xxTest @Autowired constructor(
    private val offerStoreClient: RestClient_HttpStatusCodes_Examples,
) : BaseTest() {

    @Test
    fun `expects 200`() {
        // given
        WireMockRunner.start()
        val offers = """[{"id":"offer-1","name":"Bike"}]"""
        WireMockRunner.wireMockServer.stubFor(
            get(urlEqualTo("/offers"))
                .willReturn(okJson(offers).withHeader("Connection", "close"))
        )

        // when
        val response = offerStoreClient.fetchOffers()

        // then
        response.statusCode shouldBe HttpStatus.OK
        response.body shouldBe offers
        WireMockRunner.wireMockServer.verify(
            1,
            getRequestedFor(urlEqualTo("/offers")).withHeader("Accept", equalTo("application/json"))
        )
    }

}

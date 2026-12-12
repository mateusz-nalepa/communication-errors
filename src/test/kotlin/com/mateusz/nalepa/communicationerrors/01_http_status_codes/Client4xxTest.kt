package com.mateusz.nalepa.communicationerrors.`01_http_status_codes`

import com.github.tomakehurst.wiremock.client.WireMock.*
import com.mateusz.nalepa.communicationerrors.BaseTest
import com.mateusz.nalepa.communicationerrors.infrastructure.`01_http_status_codes`.RestClient_HttpStatusCodes_Examples
import com.mateusz.nalepa.communicationerrors.wiremock.WireMockRunner
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.test.context.TestPropertySource
import org.springframework.web.client.HttpClientErrorException

@TestPropertySource(properties = ["offer-store.base-url=http://localhost:" + WireMockRunner.wireMockPort])
class Client4xxTest @Autowired constructor(
    private val offerStoreClient: RestClient_HttpStatusCodes_Examples,
) : BaseTest() {

    @ParameterizedTest(name = "expects {0}")
    @EnumSource(
        value = HttpStatus::class,
        names = ["BAD_REQUEST", "NOT_FOUND", "METHOD_NOT_ALLOWED", "UNSUPPORTED_MEDIA_TYPE", "UNPROCESSABLE_CONTENT"],
    )
    fun `4xx responses throw HttpClientErrorException`(status: HttpStatus) {
        // given
        WireMockRunner.start()
        val error = """{"message":"Invalid offer-store request"}"""
        // WireMock restarts between classes while Spring may reuse the client.
        WireMockRunner.wireMockServer.stubFor(
            get(urlEqualTo("/offers"))
                .willReturn(
                    aResponse()
                        .withStatus(status.value())
                        .withHeader("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                        .withHeader("Connection", "close")
                        .withBody(error)
                )
        )

        // when
        val exception = assertThrows<HttpClientErrorException> {
            offerStoreClient.fetchOffers()
        }

        // then
        exception.statusCode shouldBe status
        exception.responseBodyAsString shouldBe error
        WireMockRunner.wireMockServer.verify(
            1,
            getRequestedFor(urlEqualTo("/offers")).withHeader("Accept", equalTo("application/json"))
        )
    }

}

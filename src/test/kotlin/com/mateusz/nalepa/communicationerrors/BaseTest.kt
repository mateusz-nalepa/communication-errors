package com.mateusz.nalepa.communicationerrors

import com.github.tomakehurst.wiremock.WireMockServer
import com.mateusz.nalepa.communicationerrors.wiremock.WireMockRunner
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.TestInstance
import org.springframework.boot.test.context.SpringBootTest

@SpringBootTest(
    classes = [
        CommunicationErrorsApplication::class,
    ],
    webEnvironment = SpringBootTest.WebEnvironment.NONE,
)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
abstract class BaseTest {

    protected open val wireMockServer: WireMockServer
        get() = WireMockRunner.wireMockServer

    @AfterEach
    fun afterEach() {
        wireMockServer.resetAll()
    }

    @AfterAll
    fun afterAll() {
        if (wireMockServer.isRunning) {
            wireMockServer.stop()
        }
    }

}

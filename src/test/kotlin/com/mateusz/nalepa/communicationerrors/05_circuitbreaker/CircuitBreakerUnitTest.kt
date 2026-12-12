package com.mateusz.nalepa.communicationerrors.`05_circuitbreaker`

import io.github.resilience4j.circuitbreaker.CallNotPermittedException
import io.github.resilience4j.circuitbreaker.CircuitBreaker
import io.github.resilience4j.circuitbreaker.CircuitBreaker.State
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.Duration

class CircuitBreakerUnitTest {

    @Test
    fun `should open circuit breaker`() {
        // given
        val circuitBreaker = createCircuitBreaker()
        val externalService = ExternalService()

        // when
        openCircuitBreaker(circuitBreaker, externalService)

        // then rejected calls must not reach the service
        repeat(2) {
            assertThrows<CallNotPermittedException> {
                circuitBreaker.executeSupplier { externalService.call() }
            }
        }
        circuitBreaker.state shouldBe State.OPEN
        externalService.calls shouldBe 2
    }

    @Test
    fun `should open, halfOpen and then close circuit breaker`() {
        // given
        val circuitBreaker = createCircuitBreaker()
        val externalService = ExternalService()
        openCircuitBreaker(circuitBreaker, externalService)

        // when the service recovers after the open-state cooldown
        println("Time to heal!")
        externalService.willThrowException = false
        Thread.sleep(1100)

        // then two successful probes close the circuit
        circuitBreaker.executeSupplier { externalService.call() } shouldBe "OK"
        circuitBreaker.state shouldBe State.HALF_OPEN
        circuitBreaker.executeSupplier { externalService.call() } shouldBe "OK"
        circuitBreaker.state shouldBe State.CLOSED
        externalService.calls shouldBe 4
    }

    @Test
    fun `should open, halfOpen and open again circuit breaker`() {
        // given
        val circuitBreaker = createCircuitBreaker()
        val externalService = ExternalService()
        openCircuitBreaker(circuitBreaker, externalService)

        // when the service still fails after the cooldown
        println("Time to heal! Service is still unavailable.")
        Thread.sleep(1100)
        assertThrows<ExternalServiceException> {
            circuitBreaker.executeSupplier { externalService.call() }
        }
        circuitBreaker.state shouldBe State.HALF_OPEN

        assertThrows<ExternalServiceException> {
            circuitBreaker.executeSupplier { externalService.call() }
        }
        circuitBreaker.state shouldBe State.OPEN
        externalService.calls shouldBe 4

        // then further calls are rejected without reaching the service
        assertThrows<CallNotPermittedException> {
            circuitBreaker.executeSupplier { externalService.call() }
        }
        externalService.calls shouldBe 4

        // and a later recovery still closes the circuit
        println("Time to heal again! Service is healthy now.")
        externalService.willThrowException = false
        Thread.sleep(1100)
        circuitBreaker.executeSupplier { externalService.call() } shouldBe "OK"
        circuitBreaker.state shouldBe State.HALF_OPEN
        circuitBreaker.executeSupplier { externalService.call() } shouldBe "OK"
        circuitBreaker.state shouldBe State.CLOSED
        externalService.calls shouldBe 6
    }

    private fun createCircuitBreaker(): CircuitBreaker {
        val config = CircuitBreakerConfig.custom()
            .minimumNumberOfCalls(2)
            .permittedNumberOfCallsInHalfOpenState(2)
            .waitDurationInOpenState(Duration.ofSeconds(1))
            .build()
        return CircuitBreakerRegistry.of(config).circuitBreaker("testInstance").also {
            it.eventPublisher.onStateTransition { event ->
                println("!!! Circuit breaker changed from: ${event.stateTransition.fromState} to: ${event.stateTransition.toState}")
            }
        }
    }

    private fun openCircuitBreaker(circuitBreaker: CircuitBreaker, externalService: ExternalService) {
        circuitBreaker.state shouldBe State.CLOSED
        assertThrows<ExternalServiceException> {
            circuitBreaker.executeSupplier { externalService.call() }
        }
        circuitBreaker.state shouldBe State.CLOSED
        externalService.calls shouldBe 1

        assertThrows<ExternalServiceException> {
            circuitBreaker.executeSupplier { externalService.call() }
        }
        circuitBreaker.state shouldBe State.OPEN
        externalService.calls shouldBe 2
    }
}

private class ExternalService {
    var willThrowException = true
    var calls = 0
        private set

    fun call(): String {
        calls++
        println("External service has been called. Attempt: $calls")
        if (willThrowException) {
            throw ExternalServiceException()
        }
        return "OK"
    }
}

private class ExternalServiceException : RuntimeException("External service failed")

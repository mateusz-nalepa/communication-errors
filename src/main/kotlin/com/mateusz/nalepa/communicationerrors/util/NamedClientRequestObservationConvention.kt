package com.mateusz.nalepa.communicationerrors.util

import io.micrometer.common.KeyValue
import org.springframework.http.client.observation.ClientHttpObservationDocumentation.LowCardinalityKeyNames.CLIENT_NAME
import org.springframework.http.client.observation.ClientRequestObservationContext
import org.springframework.http.client.observation.DefaultClientRequestObservationConvention

data class NamedClientRequestObservationConvention(
    private val clientName: String,
) : DefaultClientRequestObservationConvention() {

    protected override fun clientName(context: ClientRequestObservationContext): KeyValue =
        KeyValue.of(CLIENT_NAME, clientName)
}

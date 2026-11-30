package eu.openaire.observatory.indicator.preset;

import gr.uoa.di.madgik.registry.exception.ResourceException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * No slot for a preset indicator's all-countries or overall query became free in time. Extends
 * {@link ResourceException} so the real message reaches the client, with 503 Service Unavailable.
 */
@ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
public class AllCountriesQueryBusyException extends ResourceException {

    public AllCountriesQueryBusyException() {
        super("Too many all-countries queries are in progress; try again shortly", HttpStatus.SERVICE_UNAVAILABLE);
    }
}

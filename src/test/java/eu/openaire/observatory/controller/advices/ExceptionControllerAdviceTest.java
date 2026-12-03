package eu.openaire.observatory.controller.advices;

import eu.openaire.observatory.indicator.validation.IndicatorAccessDeniedException;
import eu.openaire.observatory.indicator.validation.InvalidTimeRangeException;
import eu.openaire.observatory.indicator.validation.MissingRequiredFilterException;
import eu.openaire.observatory.indicator.validation.UnknownIndicatorException;
import gr.uoa.di.madgik.catalogue.exception.ServerError;
import jakarta.servlet.http.HttpServletRequest;
import com.fasterxml.jackson.databind.ObjectMapper;
import eu.openaire.observatory.indicator.api.IndicatorPresetQueryRequest;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ExceptionControllerAdviceTest {

    private final ExceptionControllerAdvice advice = new ExceptionControllerAdvice();
    private final HttpServletRequest request = mock(HttpServletRequest.class);

    @Test
    void unknownIndicatorExceptionMapsToNotFound() {
        when(request.getRequestURI()).thenReturn("/indicators/query");

        ResponseEntity<ServerError> response = advice.handleException(request, new UnknownIndicatorException("does.not.exist"));

        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
    }

    @Test
    void indicatorAccessDeniedExceptionMapsToForbidden() {
        when(request.getRequestURI()).thenReturn("/indicators/query");

        ResponseEntity<ServerError> response = advice.handleException(request, new IndicatorAccessDeniedException("publications.count"));

        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
    }

    @Test
    void missingRequiredFilterExceptionMapsToBadRequest() {
        when(request.getRequestURI()).thenReturn("/indicators/query");

        ResponseEntity<ServerError> response = advice.handleException(request, new MissingRequiredFilterException("publications.count", "country"));

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
    }

    @Test
    void invalidTimeRangeExceptionMapsToBadRequest() {
        when(request.getRequestURI()).thenReturn("/indicators/query");

        ResponseEntity<ServerError> response = advice.handleException(request, new InvalidTimeRangeException(2010, 2020, 2026));

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
    }

    @Test
    void unannotatedExceptionStillFallsBackToInternalServerError() {
        when(request.getRequestURI()).thenReturn("/indicators/query");

        ResponseEntity<ServerError> response = advice.handleException(request, new RuntimeException("boom"));

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
    }

    @Test
    void anUnknownEnumValueInTheRequestBodyMapsToBadRequestNamingTheFieldAndTheAllowedValues() {
        when(request.getRequestURI()).thenReturn("/indicators/presets/oa-1/query");
        Exception cause = null;
        try {
            new ObjectMapper().readValue("{\"seriesAggregations\": [\"AVG\", \"OVERALL\"]}",
                IndicatorPresetQueryRequest.class);
        } catch (Exception e) {
            cause = e;
        }
        var unreadable = new HttpMessageNotReadableException("JSON parse error", cause, mock(HttpInputMessage.class));

        ResponseEntity<ServerError> response = advice.handleUnreadableBody(request, unreadable);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertThat(ExceptionControllerAdvice.unreadableBodyMessage(unreadable))
            .startsWith("Invalid value 'OVERALL' for seriesAggregations[1]: allowed values are [")
            .doesNotContain("OVERALL,").doesNotContain("OVERALL]");
    }

    @Test
    void theRetiredAllCountriesAggregationsFieldIsIgnored() throws Exception {
        var request = new ObjectMapper().readValue(
            "{\"yearTo\": 2023, \"allCountriesAggregations\": [\"AVG\", \"OVERALL\"]}", IndicatorPresetQueryRequest.class);

        assertEquals(2023, request.yearTo());
    }

    @Test
    void malformedJsonMapsToBadRequest() {
        when(request.getRequestURI()).thenReturn("/indicators/query");
        var unreadable = new HttpMessageNotReadableException("JSON parse error", mock(HttpInputMessage.class));

        ResponseEntity<ServerError> response = advice.handleUnreadableBody(request, unreadable);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
    }
}

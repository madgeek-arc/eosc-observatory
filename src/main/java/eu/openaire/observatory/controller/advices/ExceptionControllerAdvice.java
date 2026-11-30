/*
 * Copyright 2021-2026 OpenAIRE AMKE
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package eu.openaire.observatory.controller.advices;

import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.exc.InvalidFormatException;
import gr.uoa.di.madgik.catalogue.controller.GenericExceptionController;
import gr.uoa.di.madgik.catalogue.exception.ServerError;
import gr.uoa.di.madgik.catalogue.exception.ValidationException;
import gr.uoa.di.madgik.registry.exception.ResourceNotFoundException;
import eu.openaire.observatory.indicator.validation.IndicatorNotYetImplementedException;
import io.sentry.Sentry;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Arrays;
import java.util.stream.Collectors;

@RestControllerAdvice
public class ExceptionControllerAdvice extends GenericExceptionController {

    @ExceptionHandler(exception = Exception.class, produces = MediaType.APPLICATION_JSON_VALUE)
    protected ResponseEntity<ServerError> handleException(HttpServletRequest req, Exception ex) {
        if (!isClientError(ex)) {
            // Forwards exception to Sentry
            Sentry.captureException(ex);
        }
        return super.handleException(req, ex);
    }

    /** A request body that can't be read, such as an unknown enum value, is a client error: HTTP 400 with the reason. */
    @ExceptionHandler(exception = HttpMessageNotReadableException.class, produces = MediaType.APPLICATION_JSON_VALUE)
    protected ResponseEntity<ServerError> handleUnreadableBody(HttpServletRequest req, HttpMessageNotReadableException ex) {
        return super.handleException(req, new ValidationException(unreadableBodyMessage(ex)));
    }

    static String unreadableBodyMessage(HttpMessageNotReadableException ex) {
        if (ex.getCause() instanceof InvalidFormatException invalid && invalid.getTargetType() != null
                && invalid.getTargetType().isEnum()) {
            String allowed = Arrays.stream(invalid.getTargetType().getEnumConstants())
                .map(Object::toString)
                .collect(Collectors.joining(", ", "[", "]"));
            return "Invalid value '%s' for %s: allowed values are %s"
                .formatted(invalid.getValue(), fieldPath(invalid), allowed);
        }
        if (ex.getCause() instanceof JsonMappingException mapping && !mapping.getPath().isEmpty()) {
            return "Invalid request body at %s: %s".formatted(fieldPath(mapping), mapping.getOriginalMessage());
        }
        return "Request body could not be read: malformed JSON or a value of the wrong type";
    }

    /** The JSON path of the offending value, e.g. {@code allCountriesAggregations[0]}. */
    private static String fieldPath(JsonMappingException ex) {
        StringBuilder path = new StringBuilder();
        for (JsonMappingException.Reference reference : ex.getPath()) {
            if (reference.getFieldName() != null) {
                path.append(path.isEmpty() ? "" : ".").append(reference.getFieldName());
            } else if (reference.getIndex() >= 0) {
                path.append('[').append(reference.getIndex()).append(']');
            }
        }
        return path.isEmpty() ? "the request body" : path.toString();
    }

    /** True for expected outcomes (4xx, or a deliberately unimplemented indicator) that should not be forwarded to Sentry as server faults. */
    private boolean isClientError(Exception ex) {
        ResponseStatus responseStatus = ex.getClass().getAnnotation(ResponseStatus.class);
        if (responseStatus != null && responseStatus.value().is4xxClientError()) {
            return true;
        }
        // Types GenericExceptionController maps to a 4xx even without a @ResponseStatus annotation.
        return ex instanceof ValidationException
            || ex instanceof ResourceNotFoundException
            || ex instanceof AccessDeniedException
            || ex instanceof IndicatorNotYetImplementedException;
    }
}

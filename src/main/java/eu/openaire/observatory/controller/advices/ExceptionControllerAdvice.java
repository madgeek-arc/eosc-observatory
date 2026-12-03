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
import org.springframework.beans.TypeMismatchException;
import org.springframework.core.convert.ConversionFailedException;
import org.springframework.core.convert.TypeDescriptor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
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

    /** Query parameters that can't be bound, such as an unknown enum value, are a client error: HTTP 400 naming them. */
    @ExceptionHandler(exception = BindException.class, produces = MediaType.APPLICATION_JSON_VALUE)
    protected ResponseEntity<ServerError> handleBindException(HttpServletRequest req, BindException ex) {
        return super.handleException(req, new ValidationException(bindingMessage(ex)));
    }

    static String bindingMessage(BindException ex) {
        if (ex.getFieldErrors().isEmpty()) {
            return "Invalid request parameters";
        }
        return ex.getFieldErrors().stream()
            .map(ExceptionControllerAdvice::fieldErrorMessage)
            .collect(Collectors.joining("; "));
    }

    private static String fieldErrorMessage(FieldError error) {
        Class<?> enumType = error.contains(TypeMismatchException.class)
            ? enumTarget(error.unwrap(TypeMismatchException.class)) : null;
        if (enumType != null) {
            String allowed = Arrays.stream(enumType.getEnumConstants())
                .map(Object::toString)
                .collect(Collectors.joining(", ", "[", "]"));
            return "Invalid value '%s' for %s: allowed values are %s"
                .formatted(rejectedValue(error), error.getField(), allowed);
        }
        return "Invalid value '%s' for %s".formatted(rejectedValue(error), error.getField());
    }

    /** The enum a parameter, or each element of a list parameter, converts to; null when it is no enum. */
    private static Class<?> enumTarget(TypeMismatchException mismatch) {
        if (mismatch.getRequiredType() != null && mismatch.getRequiredType().isEnum()) {
            return mismatch.getRequiredType();
        }
        if (mismatch.getCause() instanceof ConversionFailedException conversion) {
            TypeDescriptor target = conversion.getTargetType();
            TypeDescriptor element = target.isCollection() || target.isArray() ? target.getElementTypeDescriptor() : target;
            if (element != null && element.getType().isEnum()) {
                return element.getType();
            }
        }
        return null;
    }

    private static String rejectedValue(FieldError error) {
        Object value = error.getRejectedValue();
        return value instanceof String[] values ? String.join(",", values) : String.valueOf(value);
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

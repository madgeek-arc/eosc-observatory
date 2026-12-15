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

import gr.uoa.di.madgik.catalogue.controller.GenericExceptionController;
import gr.uoa.di.madgik.catalogue.exception.ServerError;
import io.sentry.Sentry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.stream.Collectors;

@RestControllerAdvice
public class ExceptionControllerAdvice extends GenericExceptionController {

    private static final Logger logger = LoggerFactory.getLogger(ExceptionControllerAdvice.class);

    /**
     * Answers 400 with "&lt;name&gt; is missing" when a required request parameter is not sent.
     * Not forwarded to Sentry, since it is a client error.
     */
    @ExceptionHandler(exception = MissingServletRequestParameterException.class, produces = MediaType.APPLICATION_JSON_VALUE)
    protected ResponseEntity<ServerError> handleMissingParameter(HttpServletRequest req, MissingServletRequestParameterException ex) {
        String message = ex.getParameterName() + " is missing";
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(new ServerError(HttpStatus.BAD_REQUEST, req, message));
    }

    /**
     * Answers 400 listing the violated constraints when a request parameter fails validation.
     * Not forwarded to Sentry, since it is a client error.
     */
    @ExceptionHandler(exception = HandlerMethodValidationException.class, produces = MediaType.APPLICATION_JSON_VALUE)
    protected ResponseEntity<ServerError> handleParameterValidation(HttpServletRequest req, HandlerMethodValidationException ex) {
        String message = ex.getParameterValidationResults().stream()
                .flatMap(result -> result.getResolvableErrors().stream()
                        .map(error -> result.getMethodParameter().getParameterName() + " " + error.getDefaultMessage()))
                .collect(Collectors.joining(", "));
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(new ServerError(HttpStatus.BAD_REQUEST, req, message));
    }

    /**
     * Answers 404 for a path that matches no handler or static resource. Logged at DEBUG and not forwarded to
     * Sentry, since automated scanners request such paths in bursts.
     */
    @ExceptionHandler(exception = NoResourceFoundException.class, produces = MediaType.APPLICATION_JSON_VALUE)
    protected ResponseEntity<ServerError> handleNoResource(HttpServletRequest req, NoResourceFoundException ex) {
        if (logger.isDebugEnabled()) {
            logger.debug(ex.getMessage());
        }
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ServerError(HttpStatus.NOT_FOUND, req, ex.getMessage()));
    }

    @ExceptionHandler(exception = Exception.class, produces = MediaType.APPLICATION_JSON_VALUE)
    protected ResponseEntity<ServerError> handleException(HttpServletRequest req, Exception ex) {
        // Forwards exception to Sentry
        Sentry.captureException(ex);
        return super.handleException(req, ex);
    }
}

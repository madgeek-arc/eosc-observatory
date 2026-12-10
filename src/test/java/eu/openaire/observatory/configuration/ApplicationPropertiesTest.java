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

package eu.openaire.observatory.configuration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

class ApplicationPropertiesTest {

    private final ApplicationProperties properties = new ApplicationProperties();

    @Test
    void baseUrlWinsOverTheLoginRedirectAndLosesItsTrailingSlash() {
        properties.setBaseUrl("https://observatory.example.org/ui/");
        properties.setLoginRedirect("https://other.example.org/home");

        assertEquals("https://observatory.example.org/ui/contributions", properties.frontendUrl("/contributions"));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " "})
    void blankBaseUrlFallsBackToTheLoginRedirectOrigin(String baseUrl) {
        properties.setBaseUrl(baseUrl);
        properties.setLoginRedirect("http://localhost:4200/home?tab=1");

        assertEquals("http://localhost:4200", properties.getBaseUrl());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "/home", "not a url"})
    void noLinkIsBuiltWithoutAnAbsoluteUrl(String loginRedirect) {
        properties.setLoginRedirect(loginRedirect);

        assertNull(properties.getBaseUrl());
        assertThrows(IllegalStateException.class, () -> properties.frontendUrl("/contributions"));
    }
}

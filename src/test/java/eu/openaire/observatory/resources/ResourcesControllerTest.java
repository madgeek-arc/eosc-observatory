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

package eu.openaire.observatory.resources;

import gr.uoa.di.madgik.catalogue.service.GenericResourceService;
import gr.uoa.di.madgik.registry.domain.Browsing;
import gr.uoa.di.madgik.registry.domain.Facet;
import gr.uoa.di.madgik.registry.domain.FacetFilter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.ArrayList;
import java.util.List;

import static org.hamcrest.Matchers.contains;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ResourcesControllerTest {

    private final GenericResourceService genericResourceService = mock(GenericResourceService.class);
    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(
            new ResourcesController(genericResourceService, mock(ResourcesService.class), mock(DocumentsCsvConverter.class))).build();

    @BeforeEach
    void setUp() {
        when(genericResourceService.getHighlightedResults(any())).thenAnswer(invocation -> {
            FacetFilter filter = invocation.getArgument(0);
            filter.setBrowseBy(List.of("country", "sentences", "language"));
            Browsing<Object> documents = new Browsing<>();
            documents.setResults(new ArrayList<>());
            documents.setFacets(filter.getBrowseBy().stream().map(field -> new Facet(field, field, List.of())).toList());
            return documents;
        });
    }

    @Test
    void returnsOnlyTheRequestedFacets() throws Exception {
        mockMvc.perform(get("/documents").param("browseBy", "language", "country"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.facets[*].field").value(contains("country", "language")));
    }

    @Test
    void returnsAllFacetsByDefault() throws Exception {
        mockMvc.perform(get("/documents"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.facets[*].field").value(contains("country", "sentences", "language")));
    }
}

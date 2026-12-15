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

package eu.openaire.observatory.aspect;

import com.fasterxml.jackson.databind.ObjectMapper;
import eu.openaire.observatory.service.SurveyAnswerLocks;
import eu.openaire.observatory.service.SurveyService;
import eu.openaire.observatory.service.SurveyServiceImpl;
import gr.uoa.di.madgik.catalogue.service.GenericResourceService;
import gr.uoa.di.madgik.registry.domain.Browsing;
import gr.uoa.di.madgik.registry.domain.Facet;
import gr.uoa.di.madgik.registry.domain.FacetFilter;
import gr.uoa.di.madgik.registry.domain.Value;
import org.elasticsearch.client.RestHighLevelClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;

import java.io.IOException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class FacetEnrichmentAspectTest {

    private final RestHighLevelClient client = mock(RestHighLevelClient.class);
    private SurveyService surveyService;

    @BeforeEach
    void setUp() throws IOException {
        Value value = new Value();
        value.setValue("eosc-sb");
        Facet facet = new Facet();
        facet.setField("type");
        facet.setValues(List.of(value));
        Browsing<Object> answers = new Browsing<>();
        answers.setResults(List.of());
        answers.setFacets(List.of(facet));
        GenericResourceService resources = mock(GenericResourceService.class);
        when(resources.getResults(any())).thenReturn(answers);
        when(client.search(any(), any())).thenThrow(new IOException("unavailable"));

        AspectJProxyFactory factory = new AspectJProxyFactory(new SurveyServiceImpl(null, null, resources, null, null,
                null, new ObjectMapper(), null, null, null, new SurveyAnswerLocks()));
        factory.addAspect(new FacetEnrichmentAspect(client));
        surveyService = factory.getProxy();
    }

    @Test
    void facetsAreLabelled() throws IOException {
        Browsing<?> browsing = surveyService.browseSurveyAnswersInfo(new FacetFilter());

        verify(client).search(any(), any());
        assertThat(browsing.getFacets().get(0).getValues().get(0).getLabel()).isEqualTo("Eosc-Sb");
    }

    @Test
    void namesAreNotSearchedWithoutFacets() {
        Browsing<?> browsing = surveyService.browseSurveyAnswersInfo(new FacetFilter(), false);

        verifyNoInteractions(client);
        assertThat(browsing.getFacets()).isEmpty();
    }
}

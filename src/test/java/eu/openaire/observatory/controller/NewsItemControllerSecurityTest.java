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

package eu.openaire.observatory.controller;

import eu.openaire.observatory.configuration.security.MethodSecurityConfig;
import eu.openaire.observatory.configuration.security.MethodSecurityExpressions;
import eu.openaire.observatory.domain.NewsItem;
import eu.openaire.observatory.dto.NewsItemDTO;
import eu.openaire.observatory.dto.NewsItemPatchRequest;
import eu.openaire.observatory.mappers.NewsItemMapper;
import eu.openaire.observatory.service.NewsItemService;
import eu.openaire.observatory.service.SecurityService;
import eu.openaire.observatory.service.UserPseudonymizer;
import eu.openaire.observatory.utils.OidcTestUtils;
import gr.uoa.di.madgik.registry.exception.ResourceNotFoundException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class NewsItemControllerSecurityTest {

    private static final NewsItemPatchRequest PATCH = new NewsItemPatchRequest(false, null);

    private final NewsItemService newsItemService = mock(NewsItemService.class);
    private final NewsItemMapper newsItemMapper = mock(NewsItemMapper.class);
    private final MethodSecurityExpressions expressions = mock(MethodSecurityExpressions.class);
    private AnnotationConfigApplicationContext context;
    private NewsItemController controller;

    @BeforeEach
    void setUp() {
        context = new AnnotationConfigApplicationContext();
        context.register(MethodSecurityConfig.class);
        context.registerBean(MethodSecurityExpressions.class, () -> expressions);
        context.registerBean(SecurityService.class, () -> mock(SecurityService.class));
        context.registerBean(UserPseudonymizer.class, () -> mock(UserPseudonymizer.class));
        context.registerBean(NewsItemController.class, () -> new NewsItemController(newsItemService, newsItemMapper));
        context.refresh();
        controller = context.getBean(NewsItemController.class);

        SecurityContextHolder.getContext().setAuthentication(OidcTestUtils.oidcAuthentication("user@example.org"));
        when(expressions.isStakeholderMember("sh-a")).thenReturn(true);
        when(expressions.isStakeholderManager("sh-a")).thenReturn(true);
        when(newsItemService.getOfStakeholder("sh-a", "news-b")).thenThrow(new ResourceNotFoundException("news-b", "news_item"));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        context.close();
    }

    @Test
    void itemsOfAnotherStakeholderAreNotChanged() {
        assertThrows(ResourceNotFoundException.class, () -> controller.delete("sh-a", "news-b"));
        assertThrows(ResourceNotFoundException.class, () -> controller.update("news-b", "sh-a", new NewsItemDTO()));
        assertThrows(ResourceNotFoundException.class, () -> controller.patch("news-b", "sh-a", PATCH));

        verify(newsItemService, never()).delete(any());
        verify(newsItemService, never()).update(any(), any());
        verify(newsItemService, never()).patch(any(), any());
    }

    @Test
    void ownItemsAreChanged() {
        NewsItem mapped = new NewsItem();
        when(newsItemMapper.toNewsItem(any())).thenReturn(mapped);

        controller.delete("sh-a", "news-a");
        controller.update("news-a", "sh-a", new NewsItemDTO());
        controller.patch("news-a", "sh-a", PATCH);

        verify(newsItemService).delete("news-a");
        verify(newsItemService).update("news-a", mapped);
        verify(newsItemService).patch("news-a", PATCH);
    }

    @Test
    void nonMembersAreDenied() {
        assertThrows(AccessDeniedException.class, () -> controller.delete("sh-b", "news-b"));
        assertThrows(AccessDeniedException.class, () -> controller.update("news-b", "sh-b", new NewsItemDTO()));
        assertThrows(AccessDeniedException.class, () -> controller.patch("news-b", "sh-b", PATCH));

        verifyNoInteractions(newsItemMapper);
        verify(newsItemService, never()).getOfStakeholder("sh-b", "news-b");
    }
}

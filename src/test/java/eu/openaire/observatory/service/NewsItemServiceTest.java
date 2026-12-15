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

package eu.openaire.observatory.service;

import eu.openaire.observatory.domain.NewsItem;
import gr.uoa.di.madgik.registry.exception.ResourceNotFoundException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.spy;

class NewsItemServiceTest {

    private final NewsItemService service = spy(new NewsItemService(null, null, null, null, null, null, null));

    private NewsItem stored(String stakeholderId) {
        NewsItem newsItem = new NewsItem();
        newsItem.setId("news-1");
        newsItem.setStakeholderId(stakeholderId);
        doReturn(newsItem).when(service).get("news-1");
        return newsItem;
    }

    @Test
    void returnsTheItemOfTheStakeholder() {
        NewsItem newsItem = stored("sh-a");

        assertSame(newsItem, service.getOfStakeholder("sh-a", "news-1"));
    }

    @Test
    void anItemOfAnotherStakeholderIsNotFound() {
        stored("sh-b");

        assertThrows(ResourceNotFoundException.class, () -> service.getOfStakeholder("sh-a", "news-1"));
    }

    @Test
    void anItemWithoutStakeholderIsNotFound() {
        stored(null);

        assertThrows(ResourceNotFoundException.class, () -> service.getOfStakeholder("sh-a", "news-1"));
        assertThrows(ResourceNotFoundException.class, () -> service.getOfStakeholder(null, "news-1"));
    }
}

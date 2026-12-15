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

import eu.openaire.observatory.domain.SurveySettings;
import gr.uoa.di.madgik.registry.exception.ResourceNotFoundException;

import java.util.Optional;

public interface SurveySettingsService extends CrudService<SurveySettings> {

    /**
     * @throws ResourceNotFoundException when no settings exist for the survey type
     */
    SurveySettings getByType(String surveyType);

    /**
     * Finds the settings of a survey type.
     *
     * @param surveyType the survey type
     * @return the settings, or empty when none exist for the survey type
     */
    Optional<SurveySettings> findByType(String surveyType);

    SurveySettings upsert(SurveySettings settings);

    SurveySettings deleteByType(String surveyType) throws ResourceNotFoundException;
}

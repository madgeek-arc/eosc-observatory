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

package eu.openaire.observatory.dto;

import gr.uoa.di.madgik.catalogue.ui.domain.Model;
import gr.uoa.di.madgik.catalogue.ui.domain.ModelConfiguration;
import gr.uoa.di.madgik.catalogue.ui.domain.Series;

import java.util.Date;

/**
 * The details of a survey without its sections and fields.
 */
public record SurveySummary(String id,
                            String name,
                            String description,
                            String type,
                            String subType,
                            Series series,
                            Date creationDate,
                            Date modificationDate,
                            Date submissionStartAt,
                            Date submissionCloseAt,
                            ModelConfiguration configuration,
                            boolean locked,
                            boolean active) {

    public static SurveySummary of(Model survey) {
        return new SurveySummary(
                survey.getId(),
                survey.getName(),
                survey.getDescription(),
                survey.getType(),
                survey.getSubType(),
                survey.getSeries(),
                survey.getCreationDate(),
                survey.getModificationDate(),
                survey.getSubmissionStartAt(),
                survey.getSubmissionCloseAt(),
                survey.getConfiguration(),
                survey.isLocked(),
                survey.isActive());
    }
}

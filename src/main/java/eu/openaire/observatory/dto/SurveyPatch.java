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

import java.util.Date;
import java.util.Optional;

/**
 * Changes to the submission settings of a survey. A field that is missing from the request is {@code null} and leaves the
 * survey's value as it is. A date that is sent as {@code null} is an empty {@link Optional} and clears the survey's date.
 */
public class SurveyPatch {

    private Boolean active;
    private Optional<Date> submissionStartAt;
    private Optional<Date> submissionCloseAt;

    public void applyTo(Model survey) {
        if (active != null) {
            survey.setActive(active);
        }
        if (submissionStartAt != null) {
            survey.setSubmissionStartAt(submissionStartAt.orElse(null));
        }
        if (submissionCloseAt != null) {
            survey.setSubmissionCloseAt(submissionCloseAt.orElse(null));
        }
    }

    public Boolean getActive() {
        return active;
    }

    public void setActive(Boolean active) {
        this.active = active;
    }

    public Optional<Date> getSubmissionStartAt() {
        return submissionStartAt;
    }

    public void setSubmissionStartAt(Optional<Date> submissionStartAt) {
        this.submissionStartAt = submissionStartAt;
    }

    public Optional<Date> getSubmissionCloseAt() {
        return submissionCloseAt;
    }

    public void setSubmissionCloseAt(Optional<Date> submissionCloseAt) {
        this.submissionCloseAt = submissionCloseAt;
    }
}

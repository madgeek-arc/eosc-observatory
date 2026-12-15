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

package eu.openaire.observatory.permissions;

import gr.uoa.di.madgik.catalogue.ui.domain.Model;

import java.util.List;

/**
 * The actions stakeholder users may perform on a survey answer, based on whether its survey is open and
 * whether the answer is validated.
 */
public final class SurveyAnswerPermissions {

    private SurveyAnswerPermissions() {
    }

    /**
     * @return whether the answers of the survey can be changed: it is active and not locked.
     */
    public static boolean isOpen(Model survey) {
        return survey.isActive() && !survey.isLocked();
    }

    public static List<String> forManager(boolean open, boolean validated) {
        if (!open) {
            return List.of(Permissions.READ.getKey());
        }
        return validated
                ? List.of(Permissions.READ.getKey(), Permissions.MANAGE.getKey())
                : List.of(Permissions.READ.getKey(), Permissions.WRITE.getKey(), Permissions.MANAGE.getKey());
    }

    public static List<String> forContributor(boolean open, boolean validated) {
        return open && !validated
                ? List.of(Permissions.READ.getKey(), Permissions.WRITE.getKey())
                : List.of(Permissions.READ.getKey());
    }
}

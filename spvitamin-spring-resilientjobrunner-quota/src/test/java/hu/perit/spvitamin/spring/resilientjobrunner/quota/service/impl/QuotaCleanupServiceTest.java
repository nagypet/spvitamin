/*
 * Copyright 2020-2025 the original author or authors.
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

package hu.perit.spvitamin.spring.resilientjobrunner.quota.service.impl;

import hu.perit.spvitamin.spring.resilientjobrunner.quota.config.QuotaCleanupProperties;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronExpression;

import static org.assertj.core.api.Assertions.assertThat;

class QuotaCleanupServiceTest
{
    @Test
    void defaultCron_shouldBeValidAndConsistent() throws Exception
    {
        String annotationCron = QuotaCleanupService.class.getMethod("cleanup").getAnnotation(Scheduled.class).cron();
        String resolvedCron = new StandardEnvironment().resolveRequiredPlaceholders(annotationCron);

        assertThat(CronExpression.isValidExpression(resolvedCron)).isTrue();
        assertThat(resolvedCron).isEqualTo(new QuotaCleanupProperties().getCron());
    }
}

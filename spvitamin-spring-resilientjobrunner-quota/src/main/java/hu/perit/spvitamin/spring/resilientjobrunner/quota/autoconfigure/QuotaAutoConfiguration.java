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

package hu.perit.spvitamin.spring.resilientjobrunner.quota.autoconfigure;

import hu.perit.spvitamin.spring.resilientjobrunner.quota.config.QuotaCleanupProperties;
import hu.perit.spvitamin.spring.resilientjobrunner.quota.db.repo.QuotaCounterRepo;
import hu.perit.spvitamin.spring.resilientjobrunner.quota.service.impl.QuotaCleanupService;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Auto-configuration for the quota module.
 *
 * <p>{@code QuotaManagerImpl} is registered via its own {@code @Service} annotation —
 * no explicit bean definition is needed here.
 *
 * <p>The optional cleanup scheduler is activated by setting
 * {@code spvitamin.quota.cleanup.enabled=true}.
 */
@AutoConfiguration
@EnableConfigurationProperties(QuotaCleanupProperties.class)
public class QuotaAutoConfiguration
{
    /**
     * Activated only when {@code spvitamin.quota.cleanup.enabled=true}.
     * The inner {@code @Configuration + @EnableScheduling} ensures Spring Scheduling is turned on
     * only for this conditional path, without forcing it on the whole application.
     */
    @Configuration
    @ConditionalOnProperty(name = "spvitamin.quota.cleanup.enabled", havingValue = "true")
    @EnableScheduling
    static class CleanupConfiguration
    {
        @Bean
        public QuotaCleanupService quotaCleanupService(QuotaCounterRepo repo, QuotaCleanupProperties properties)
        {
            return new QuotaCleanupService(repo, properties);
        }
    }
}

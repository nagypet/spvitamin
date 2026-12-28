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
import hu.perit.spvitamin.spring.resilientjobrunner.quota.db.repo.QuotaCounterRepo;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;

/**
 * Deletes expired {@code quota_counter} rows.
 *
 * <p>This bean is only registered when {@code spvitamin.quota.cleanup.enabled=true}
 * (see {@link hu.perit.spvitamin.spring.resilientjobrunner.quota.autoconfigure.QuotaAutoConfiguration}).
 * The {@link Scheduled} annotation uses a cron expression read from properties at startup.
 */
@RequiredArgsConstructor
@Slf4j
public class QuotaCleanupService
{
    private final QuotaCounterRepo repo;
    private final QuotaCleanupProperties properties;


    /**
     * Deletes all counter rows whose {@code window_start} is older than
     * {@code now - retention}.
     */
    @Transactional
    @Scheduled(cron = "${spvitamin.quota.cleanup.cron:0 17 3 * * *}")
    public void cleanup()
    {
        OffsetDateTime cutoff = OffsetDateTime.now().minus(properties.getRetention());
        int deleted = repo.deleteByWindowStartBefore(cutoff);
        if (deleted > 0)
        {
            log.info("Quota cleanup: deleted {} expired counter rows (window_start < {})", deleted, cutoff);
        }
        else
        {
            log.debug("Quota cleanup: no expired counter rows found");
        }
    }
}

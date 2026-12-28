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

import hu.perit.spvitamin.spring.resilientjobrunner.quota.db.entity.QuotaCounterEntity;
import hu.perit.spvitamin.spring.resilientjobrunner.quota.db.repo.QuotaCounterRepo;
import hu.perit.spvitamin.spring.resilientjobrunner.quota.model.QuotaConfig;
import hu.perit.spvitamin.spring.resilientjobrunner.quota.model.QuotaResult;
import hu.perit.spvitamin.spring.resilientjobrunner.quota.model.QuotaWindow;
import hu.perit.spvitamin.spring.resilientjobrunner.quota.service.api.QuotaManager;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

@Service
@Slf4j
public class QuotaManagerImpl implements QuotaManager
{
    private final QuotaCounterRepo repo;
    private final TransactionTemplate newTransaction;


    public QuotaManagerImpl(QuotaCounterRepo repo, PlatformTransactionManager transactionManager)
    {
        this.repo = repo;
        this.newTransaction = new TransactionTemplate(transactionManager);
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }


    @Override
    @Transactional
    public QuotaResult tryConsume(String quotaKey, QuotaConfig config)
    {
        OffsetDateTime maxRetryAfter = null;
        List<QuotaCounterEntity> toIncrement = new ArrayList<>();

        for (QuotaWindow window : config.getWindows())
        {
            OffsetDateTime windowStart = calculateWindowStart(window);
            long durationSeconds = window.getDuration().getSeconds();

            QuotaCounterEntity counter = getOrCreate(quotaKey, windowStart, durationSeconds);

            if (counter.getCount() >= window.getLimit())
            {
                OffsetDateTime resetTime = calculateWindowEnd(window, windowStart);
                if (maxRetryAfter == null || resetTime.isAfter(maxRetryAfter))
                {
                    maxRetryAfter = resetTime;
                }
            }
            else
            {
                toIncrement.add(counter);
            }
        }

        if (maxRetryAfter != null)
        {
            log.debug("Quota exceeded for key '{}'. Retry after: {}", quotaKey, maxRetryAfter);
            return QuotaResult.denied(maxRetryAfter);
        }

        toIncrement.forEach(c -> c.setCount(c.getCount() + 1));
        return QuotaResult.allowed();
    }


    /**
     * Looks up the counter with a pessimistic write lock. If no row exists yet, creates one in a
     * separate {@code REQUIRES_NEW} transaction (so a concurrent duplicate-insert failure only
     * rolls back that sub-transaction, not the outer one). After the create attempt — whether it
     * succeeded or was beaten by a concurrent insert — the method re-reads the row with a lock
     * inside the outer transaction.
     */
    private QuotaCounterEntity getOrCreate(String quotaKey, OffsetDateTime windowStart, long durationSeconds)
    {
        // Fast path: row already exists — acquire the pessimistic lock directly.
        var existing = repo.findByQuotaKeyAndWindowStartAndWindowDurationSeconds(quotaKey, windowStart, durationSeconds);
        if (existing.isPresent())
        {
            return existing.get();
        }

        // Slow path: row does not exist yet — create it in an inner transaction.
        // Using REQUIRES_NEW so that a DataIntegrityViolationException (concurrent insert)
        // only rolls back this inner transaction, leaving the outer one intact.
        try
        {
            this.newTransaction.executeWithoutResult(status -> createCounter(quotaKey, windowStart, durationSeconds));
        }
        catch (DataIntegrityViolationException e)
        {
            // Another thread inserted concurrently — that's fine, we'll read it below.
            log.debug("Concurrent quota counter creation for key='{}', windowStart={} — will read the existing row.", quotaKey, windowStart);
        }

        // Re-read with pessimistic lock inside the outer transaction.
        return repo.findByQuotaKeyAndWindowStartAndWindowDurationSeconds(quotaKey, windowStart, durationSeconds)
                .orElseThrow(() -> new IllegalStateException(
                        String.format("Quota counter not found after creation for key='%s', windowStart=%s", quotaKey, windowStart)));
    }


    private void createCounter(String quotaKey, OffsetDateTime windowStart, long durationSeconds)
    {
        QuotaCounterEntity entity = new QuotaCounterEntity();
        entity.setQuotaKey(quotaKey);
        entity.setWindowStart(windowStart);
        entity.setWindowDurationSeconds(durationSeconds);
        entity.setCount(0);
        repo.saveAndFlush(entity);
    }


    private static OffsetDateTime calculateWindowStart(QuotaWindow window)
    {
        return window.isCalendarDay()
                ? calculateDayStart(window.getZoneId(), Instant.now())
                : calculateWindowStart(window.getDuration().getSeconds());
    }


    private static OffsetDateTime calculateWindowEnd(QuotaWindow window, OffsetDateTime windowStart)
    {
        return window.isCalendarDay()
                ? calculateNextDayStart(window.getZoneId(), windowStart.toInstant())
                : windowStart.plus(window.getDuration());
    }


    static OffsetDateTime calculateDayStart(ZoneId zoneId, Instant instant)
    {
        return toUtc(instant.atZone(zoneId).toLocalDate().atStartOfDay(zoneId).toInstant());
    }


    // A calendar day may last 23 or 25 hours because of daylight saving changes
    static OffsetDateTime calculateNextDayStart(ZoneId zoneId, Instant instant)
    {
        return toUtc(instant.atZone(zoneId).toLocalDate().plusDays(1).atStartOfDay(zoneId).toInstant());
    }


    private static OffsetDateTime toUtc(Instant instant)
    {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }


    /**
     * Calculates the start of the current fixed window aligned to UTC epoch multiples.
     *
     * <p>Examples for a 3600-second (1 hour) window at 14:37 UTC:
     * <pre>
     *   epochSecond = 14:37 in epoch seconds
     *   windowStartEpoch = floor(epochSecond / 3600) * 3600  →  14:00 UTC
     * </pre>
     */
    static OffsetDateTime calculateWindowStart(long windowDurationSeconds)
    {
        long epochSecond = Instant.now().getEpochSecond();
        long windowStartEpoch = (epochSecond / windowDurationSeconds) * windowDurationSeconds;
        return toUtc(Instant.ofEpochSecond(windowStartEpoch));
    }
}

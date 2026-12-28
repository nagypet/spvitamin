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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class QuotaManagerImplTest
{
    private static final ZoneId BUDAPEST = ZoneId.of("Europe/Budapest");

    @Mock
    private QuotaCounterRepo repo;
    @Mock
    private PlatformTransactionManager transactionManager;

    @InjectMocks
    private QuotaManagerImpl quotaManager;


    // -------------------------------------------------------------------------
    // calculateWindowStart
    // -------------------------------------------------------------------------


    @Test
    void calculateWindowStart_minuteWindow_secondsAreZero()
    {
        OffsetDateTime result = QuotaManagerImpl.calculateWindowStart(60L);

        assertThat(result.getSecond()).isEqualTo(0);
        assertThat(result.getNano()).isEqualTo(0);
        assertThat(result.getOffset()).isEqualTo(ZoneOffset.UTC);
    }


    @Test
    void calculateWindowStart_hourWindow_minutesAndSecondsAreZero()
    {
        OffsetDateTime result = QuotaManagerImpl.calculateWindowStart(3600L);

        assertThat(result.getMinute()).isEqualTo(0);
        assertThat(result.getSecond()).isEqualTo(0);
    }


    @Test
    void calculateWindowStart_dayWindow_alignsToMidnightUtc()
    {
        OffsetDateTime result = QuotaManagerImpl.calculateWindowStart(86400L);

        assertThat(result.getHour()).isEqualTo(0);
        assertThat(result.getMinute()).isEqualTo(0);
        assertThat(result.getSecond()).isEqualTo(0);
        assertThat(result.getOffset()).isEqualTo(ZoneOffset.UTC);
    }


    @Test
    void calculateWindowStart_twoCallsInSameWindow_returnSameValue()
    {
        OffsetDateTime first = QuotaManagerImpl.calculateWindowStart(3600L);
        OffsetDateTime second = QuotaManagerImpl.calculateWindowStart(3600L);

        assertThat(first).isEqualTo(second);
    }


    // -------------------------------------------------------------------------
    // calculateDayStart, calculateNextDayStart
    // -------------------------------------------------------------------------


    @ParameterizedTest
    @CsvSource({
            // now, start of the local day, end of the local day
            "2026-12-24T22:59:59Z, 2026-12-23T23:00:00Z, 2026-12-24T23:00:00Z", // last second of the winter day
            "2026-12-24T23:00:00Z, 2026-12-24T23:00:00Z, 2026-12-25T23:00:00Z", // local midnight
            "2026-07-01T10:00:00Z, 2026-06-30T22:00:00Z, 2026-07-01T22:00:00Z", // summer time
            "2026-03-29T10:00:00Z, 2026-03-28T23:00:00Z, 2026-03-29T22:00:00Z", // 23 hours long day
            "2026-10-25T22:30:00Z, 2026-10-24T22:00:00Z, 2026-10-25T23:00:00Z"  // 25 hours long day
    })
    void dailyWindow_shouldLastFromLocalMidnightToLocalMidnight(Instant now, Instant expectedStart, Instant expectedEnd)
    {
        OffsetDateTime start = QuotaManagerImpl.calculateDayStart(BUDAPEST, now);

        assertThat(start.toInstant()).isEqualTo(expectedStart);
        assertThat(QuotaManagerImpl.calculateNextDayStart(BUDAPEST, start.toInstant()).toInstant()).isEqualTo(expectedEnd);
    }


    @Test
    void tryConsume_dailyWindow_atLimit_setsRetryAfterToNextLocalMidnight()
    {
        givenCounter(86400L, entityWithCount(500));
        QuotaConfig config = QuotaConfig.builder().dailyWindow(BUDAPEST, 500).build();

        QuotaResult result = quotaManager.tryConsume("key", config);

        assertThat(result.isAllowed()).isFalse();
        assertThat(result.getRetryAfter().atZoneSameInstant(BUDAPEST).toLocalTime()).isEqualTo(LocalTime.MIDNIGHT);
        assertThat(result.getRetryAfter()).isAfter(OffsetDateTime.now());
    }


    // -------------------------------------------------------------------------
    // tryConsume — missing counter
    // -------------------------------------------------------------------------


    @Test
    void tryConsume_counterCreatedConcurrently_rollsBackOnlyTheNewTransaction()
    {
        QuotaCounterEntity entity = entityWithCount(0);
        when(repo.findByQuotaKeyAndWindowStartAndWindowDurationSeconds(any(), any(), eq(60L))).thenReturn(Optional.empty(), Optional.of(entity));
        when(repo.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("duplicate"));
        QuotaConfig config = QuotaConfig.builder().window(Duration.ofMinutes(1), 5).build();

        QuotaResult result = quotaManager.tryConsume("key", config);

        assertThat(result.isAllowed()).isTrue();
        assertThat(entity.getCount()).isEqualTo(1);
        ArgumentCaptor<TransactionDefinition> transaction = ArgumentCaptor.forClass(TransactionDefinition.class);
        verify(transactionManager).getTransaction(transaction.capture());
        assertThat(transaction.getValue().getPropagationBehavior()).isEqualTo(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        verify(transactionManager).rollback(any());
    }


    // -------------------------------------------------------------------------
    // tryConsume — single window
    // -------------------------------------------------------------------------


    @Test
    void tryConsume_singleWindow_underLimit_returnsAllowed()
    {
        givenCounter(60L, entityWithCount(0));
        QuotaConfig config = QuotaConfig.builder().window(Duration.ofMinutes(1), 5).build();

        QuotaResult result = quotaManager.tryConsume("key", config);

        assertThat(result.isAllowed()).isTrue();
        assertThat(result.getRetryAfter()).isNull();
    }


    @Test
    void tryConsume_singleWindow_underLimit_incrementsCount()
    {
        QuotaCounterEntity entity = entityWithCount(2);
        givenCounter(60L, entity);
        QuotaConfig config = QuotaConfig.builder().window(Duration.ofMinutes(1), 5).build();

        quotaManager.tryConsume("key", config);

        assertThat(entity.getCount()).isEqualTo(3);
    }


    @Test
    void tryConsume_singleWindow_atLimit_returnsDenied()
    {
        givenCounter(60L, entityWithCount(5));
        QuotaConfig config = QuotaConfig.builder().window(Duration.ofMinutes(1), 5).build();

        QuotaResult result = quotaManager.tryConsume("key", config);

        assertThat(result.isAllowed()).isFalse();
        assertThat(result.getRetryAfter()).isNotNull();
    }


    @Test
    void tryConsume_singleWindow_atLimit_setsRetryAfterToWindowEnd()
    {
        long durationSeconds = 60L;
        OffsetDateTime windowStart = QuotaManagerImpl.calculateWindowStart(durationSeconds);
        OffsetDateTime expectedRetryAfter = windowStart.plusSeconds(durationSeconds);

        givenCounter(durationSeconds, entityWithCount(5));
        QuotaConfig config = QuotaConfig.builder().window(Duration.ofMinutes(1), 5).build();

        QuotaResult result = quotaManager.tryConsume("key", config);

        assertThat(result.getRetryAfter()).isEqualTo(expectedRetryAfter);
    }


    @Test
    void tryConsume_singleWindow_atLimit_doesNotIncrementCount()
    {
        QuotaCounterEntity entity = entityWithCount(5);
        givenCounter(60L, entity);
        QuotaConfig config = QuotaConfig.builder().window(Duration.ofMinutes(1), 5).build();

        quotaManager.tryConsume("key", config);

        assertThat(entity.getCount()).isEqualTo(5);
    }


    // -------------------------------------------------------------------------
    // tryConsume — multiple windows
    // -------------------------------------------------------------------------


    @Test
    void tryConsume_multipleWindows_allUnderLimit_returnsAllowed()
    {
        givenCounter(60L, entityWithCount(0));
        givenCounter(3600L, entityWithCount(0));
        QuotaConfig config = QuotaConfig.builder()
                .window(Duration.ofMinutes(1), 5)
                .window(Duration.ofHours(1), 100)
                .build();

        QuotaResult result = quotaManager.tryConsume("key", config);

        assertThat(result.isAllowed()).isTrue();
    }


    @Test
    void tryConsume_multipleWindows_allUnderLimit_incrementsBothCounters()
    {
        QuotaCounterEntity minuteEntity = entityWithCount(1);
        QuotaCounterEntity hourEntity = entityWithCount(10);
        givenCounter(60L, minuteEntity);
        givenCounter(3600L, hourEntity);
        QuotaConfig config = QuotaConfig.builder()
                .window(Duration.ofMinutes(1), 5)
                .window(Duration.ofHours(1), 100)
                .build();

        quotaManager.tryConsume("key", config);

        assertThat(minuteEntity.getCount()).isEqualTo(2);
        assertThat(hourEntity.getCount()).isEqualTo(11);
    }


    @Test
    void tryConsume_multipleWindows_minuteLimitExceeded_returnsDenied()
    {
        givenCounter(60L, entityWithCount(5));    // at limit
        givenCounter(3600L, entityWithCount(10)); // under limit
        QuotaConfig config = QuotaConfig.builder()
                .window(Duration.ofMinutes(1), 5)
                .window(Duration.ofHours(1), 100)
                .build();

        QuotaResult result = quotaManager.tryConsume("key", config);

        assertThat(result.isAllowed()).isFalse();
    }


    @Test
    void tryConsume_multipleWindows_oneExceeded_doesNotIncrementAnyCounter()
    {
        QuotaCounterEntity minuteEntity = entityWithCount(5);  // at limit
        QuotaCounterEntity hourEntity = entityWithCount(10);   // under limit — still not incremented
        givenCounter(60L, minuteEntity);
        givenCounter(3600L, hourEntity);
        QuotaConfig config = QuotaConfig.builder()
                .window(Duration.ofMinutes(1), 5)
                .window(Duration.ofHours(1), 100)
                .build();

        quotaManager.tryConsume("key", config);

        assertThat(minuteEntity.getCount()).isEqualTo(5);
        assertThat(hourEntity.getCount()).isEqualTo(10);
    }


    @Test
    void tryConsume_multipleWindows_bothExceeded_returnsLatestRetryAfter()
    {
        // The hour window resets later than the minute window, so its retryAfter wins.
        long minuteSeconds = 60L;
        long hourSeconds = 3600L;
        OffsetDateTime minuteWindowStart = QuotaManagerImpl.calculateWindowStart(minuteSeconds);
        OffsetDateTime hourWindowStart = QuotaManagerImpl.calculateWindowStart(hourSeconds);
        OffsetDateTime minuteRetryAfter = minuteWindowStart.plusSeconds(minuteSeconds);
        OffsetDateTime hourRetryAfter = hourWindowStart.plusSeconds(hourSeconds);

        givenCounter(minuteSeconds, entityWithCount(5));   // at limit
        givenCounter(hourSeconds, entityWithCount(100));   // at limit
        QuotaConfig config = QuotaConfig.builder()
                .window(Duration.ofMinutes(1), 5)
                .window(Duration.ofHours(1), 100)
                .build();

        QuotaResult result = quotaManager.tryConsume("key", config);

        assertThat(result.isAllowed()).isFalse();
        assertThat(hourRetryAfter).isAfter(minuteRetryAfter);
        assertThat(result.getRetryAfter()).isEqualTo(hourRetryAfter);
    }


    // -------------------------------------------------------------------------
    // helpers
    // -------------------------------------------------------------------------


    private void givenCounter(long durationSeconds, QuotaCounterEntity entity)
    {
        when(repo.findByQuotaKeyAndWindowStartAndWindowDurationSeconds(
                eq("key"), any(OffsetDateTime.class), eq(durationSeconds)))
                .thenReturn(Optional.of(entity));
    }


    private static QuotaCounterEntity entityWithCount(int count)
    {
        QuotaCounterEntity entity = new QuotaCounterEntity();
        entity.setCount(count);
        return entity;
    }
}

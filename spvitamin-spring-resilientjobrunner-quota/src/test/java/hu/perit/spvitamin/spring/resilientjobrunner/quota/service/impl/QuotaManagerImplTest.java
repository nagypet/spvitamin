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
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class QuotaManagerImplTest
{
    @Mock
    private QuotaCounterRepo repo;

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

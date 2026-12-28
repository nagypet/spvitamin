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

package hu.perit.spvitamin.spring.resilientjobrunner.privates;

import hu.perit.spvitamin.spring.resilientjobrunner.AbstractProcessor;
import hu.perit.spvitamin.spring.resilientjobrunner.JobPostponedException;
import hu.perit.spvitamin.spring.resilientjobrunner.ProcessorType;
import hu.perit.spvitamin.spring.resilientjobrunner.ResilientJobStatus;
import hu.perit.spvitamin.spring.resilientjobrunner.RetryTimeOverride;
import hu.perit.spvitamin.spring.resilientjobrunner.config.ResilientJobProperties;
import hu.perit.spvitamin.spring.resilientjobrunner.db.entity.ResilientJobEntity;
import hu.perit.spvitamin.spring.resilientjobrunner.service.api.ResilientJobEntityService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class BJobTest
{
    private static final Long JOB_ID = 42L;
    private static final List<Duration> RETRY_DELAYS =
            List.of(Duration.ofMinutes(1), Duration.ofMinutes(5), Duration.ofMinutes(15), Duration.ofMinutes(60));

    private final ResilientJobEntityService entityService = mock(ResilientJobEntityService.class);
    private final ResilientJobProperties properties = new ResilientJobProperties();
    private final ResilientJobEntity entity = new ResilientJobEntity();


    @BeforeEach
    void setUp()
    {
        this.entity.setId(JOB_ID);
        this.entity.setRetryCount(0L);
        this.entity.setProcessingFirstStartedTimestamp(OffsetDateTime.now());
    }


    // -------------------------------------------------------------------------
    // Fixed retry delays
    // -------------------------------------------------------------------------


    @ParameterizedTest
    @CsvSource({"0,1", "1,5", "2,15", "3,60"})
    void fixedRetryDelays_shouldBeSelectedByRetryCount(long retryCount, long expectedMinutes) throws Exception
    {
        this.properties.getRetryDelays().addAll(RETRY_DELAYS);
        this.entity.setRetryCount(retryCount);

        run(new IllegalStateException("failed"));

        assertThat(savedRetryTimestamp()).isCloseTo(OffsetDateTime.now().plusMinutes(expectedMinutes), within(10, ChronoUnit.SECONDS));
    }


    @Test
    void fixedRetryDelays_exhausted_shouldEndInError() throws Exception
    {
        this.properties.getRetryDelays().addAll(RETRY_DELAYS);
        this.entity.setRetryCount(4L);

        TestProcessor processor = run(new IllegalStateException("failed"));

        verify(this.entityService).saveError(eq(JOB_ID), eq(ResilientJobStatus.ERROR), eq(null), any());
        assertThat(processor.onErrorCalled).isTrue();
    }


    @Test
    void fixedRetryDelays_shouldIgnoreRetryTimeout() throws Exception
    {
        this.properties.getRetryDelays().addAll(RETRY_DELAYS);
        this.properties.setRetryTimeout(Duration.ofHours(2));
        this.entity.setRetryCount(1L);
        this.entity.setProcessingFirstStartedTimestamp(OffsetDateTime.now().minusDays(3));

        run(new IllegalStateException("failed"));

        assertThat(savedRetryTimestamp()).isNotNull();
    }


    @Test
    void retryTimeOverride_shouldWinOverFixedRetryDelays() throws Exception
    {
        this.properties.getRetryDelays().addAll(RETRY_DELAYS);
        OffsetDateTime retryAfter = OffsetDateTime.now().plusMinutes(7);

        run(new RetryAtException(retryAfter));

        assertThat(savedRetryTimestamp()).isEqualTo(retryAfter);
    }


    // -------------------------------------------------------------------------
    // Default behaviour without fixed retry delays
    // -------------------------------------------------------------------------


    @ParameterizedTest
    @CsvSource({"0,5", "1,10", "2,20", "3,40", "10,300"})
    void withoutFixedRetryDelays_shouldBackOffExponentially(long retryCount, long expectedSeconds) throws Exception
    {
        this.entity.setRetryCount(retryCount);

        run(new IllegalStateException("failed"));

        assertThat(savedRetryTimestamp()).isCloseTo(OffsetDateTime.now().plusSeconds(expectedSeconds), within(2, ChronoUnit.SECONDS));
    }


    @Test
    void withoutFixedRetryDelays_retryTimeoutReached_shouldEndInError() throws Exception
    {
        this.entity.setRetryCount(3L);
        this.entity.setProcessingFirstStartedTimestamp(OffsetDateTime.now().minusDays(2));

        TestProcessor processor = run(new IllegalStateException("failed"));

        verify(this.entityService).saveError(eq(JOB_ID), eq(ResilientJobStatus.ERROR), eq(null), any());
        assertThat(processor.onErrorCalled).isTrue();
    }


    @Test
    void missingRetryCount_shouldBeTreatedAsZero() throws Exception
    {
        this.entity.setRetryCount(null);

        run(new IllegalStateException("failed"));

        assertThat(savedRetryTimestamp()).isCloseTo(OffsetDateTime.now().plusSeconds(5), within(2, ChronoUnit.SECONDS));
    }


    // -------------------------------------------------------------------------
    // Postponement
    // -------------------------------------------------------------------------


    @Test
    void postponedJob_shouldNotCountAsFailure() throws Exception
    {
        this.properties.getRetryDelays().addAll(RETRY_DELAYS);
        this.entity.setRetryCount(4L);
        this.entity.setProcessingFirstStartedTimestamp(OffsetDateTime.now().minusDays(30));
        OffsetDateTime postponedUntil = OffsetDateTime.now().plusHours(1);

        TestProcessor processor = run(new JobPostponedException("Daily limit reached", postponedUntil));

        verify(this.entityService).postpone(JOB_ID, postponedUntil);
        verify(this.entityService, never()).saveError(any(), any(), any(), any());
        verify(this.entityService, never()).deleteById(any());
        assertThat(processor.onErrorCalled).isFalse();
    }


    // -------------------------------------------------------------------------
    // helpers
    // -------------------------------------------------------------------------


    private TestProcessor run(Exception exception) throws Exception
    {
        TestProcessor processor = new TestProcessor(this.properties, exception);
        new BJob(this.entity, processor, this.entityService).execute();
        return processor;
    }


    private OffsetDateTime savedRetryTimestamp()
    {
        ArgumentCaptor<OffsetDateTime> captor = ArgumentCaptor.forClass(OffsetDateTime.class);
        verify(this.entityService).saveError(eq(JOB_ID), eq(ResilientJobStatus.CREATED), captor.capture(), any());
        return captor.getValue();
    }


    private static class TestProcessor extends AbstractProcessor
    {
        private final Exception exception;
        private boolean onErrorCalled = false;


        TestProcessor(ResilientJobProperties properties, Exception exception)
        {
            super(ProcessorType.of("test", 1L), properties);
            this.exception = exception;
        }


        @Override
        public void processJob(ResilientJobEntity entity) throws Exception
        {
            throw this.exception;
        }


        @Override
        public void onError(ResilientJobEntity entity, Exception e)
        {
            this.onErrorCalled = true;
        }
    }


    private static class RetryAtException extends RuntimeException implements RetryTimeOverride
    {
        private final OffsetDateTime retryAfter;


        RetryAtException(OffsetDateTime retryAfter)
        {
            this.retryAfter = retryAfter;
        }


        @Override
        public OffsetDateTime getRetryAfter()
        {
            return this.retryAfter;
        }
    }
}

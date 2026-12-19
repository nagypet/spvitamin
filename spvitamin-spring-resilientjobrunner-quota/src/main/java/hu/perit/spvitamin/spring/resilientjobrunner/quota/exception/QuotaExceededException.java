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

package hu.perit.spvitamin.spring.resilientjobrunner.quota.exception;

import hu.perit.spvitamin.spring.resilientjobrunner.RetryTimeOverride;
import lombok.Getter;

import java.time.OffsetDateTime;

/**
 * Thrown by {@link hu.perit.spvitamin.spring.resilientjobrunner.quota.processor.QuotaAwareAbstractProcessor}
 * when all quota windows for the current key are exhausted.
 *
 * <p>Implements {@link RetryTimeOverride} so that {@code BJob} schedules the retry exactly at
 * the quota-window reset time instead of using the default exponential backoff.
 *
 * <p>The exception is both <em>retryable</em> and <em>item-related</em> (see
 * {@code QuotaAwareAbstractProcessor.isRetryableException} /
 * {@code isItemRelatedException}), which means:
 * <ul>
 *   <li>the job will be rescheduled to {@code retryAfter};</li>
 *   <li>the batch continues processing remaining jobs (they will also be rescheduled).</li>
 * </ul>
 */
@Getter
public class QuotaExceededException extends RuntimeException implements RetryTimeOverride
{
    private final OffsetDateTime retryAfter;

    public QuotaExceededException(String quotaKey, OffsetDateTime retryAfter)
    {
        super(String.format("Quota exceeded for key '%s'. Retry after: %s", quotaKey, retryAfter));
        this.retryAfter = retryAfter;
    }
}

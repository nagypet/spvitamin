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

package hu.perit.spvitamin.spring.resilientjobrunner;

import java.time.OffsetDateTime;

/**
 * Exceptions implementing this interface can override the default exponential-backoff retry
 * scheduling. When a {@code BJob} catches such an exception, it uses {@link #getRetryAfter()}
 * as the {@code nextRetryTimestamp} instead of calculating it from the retry count.
 *
 * <p>Typical use-case: a quota-exhaustion exception that knows exactly when the quota window
 * resets, e.g. {@code QuotaExceededException}.
 */
public interface RetryTimeOverride
{
    OffsetDateTime getRetryAfter();
}

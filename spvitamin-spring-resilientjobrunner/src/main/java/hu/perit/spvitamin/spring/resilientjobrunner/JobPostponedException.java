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

import lombok.Getter;

import java.time.OffsetDateTime;

/**
 * Thrown by a processor when the job cannot run right now, although nothing went wrong, e.g. it has to wait for a free
 * quota window or for a manually released stop.
 *
 * <p>In contrast to {@link RetryTimeOverride}, a postponement is not a failed attempt: it neither increments the
 * {@code retryCount} nor is it limited by the {@code retry-timeout}, and it is logged without a stack trace. The batch
 * continues with the remaining jobs.
 */
@Getter
public class JobPostponedException extends RuntimeException
{
    private final OffsetDateTime postponedUntil;

    public JobPostponedException(String reason, OffsetDateTime postponedUntil)
    {
        super(reason);
        this.postponedUntil = postponedUntil;
    }
}

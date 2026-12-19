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

package hu.perit.spvitamin.spring.resilientjobrunner.quota.model;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.time.OffsetDateTime;

/**
 * Result of a {@code QuotaManager.tryConsume()} call.
 *
 * <ul>
 *   <li>{@code allowed = true} — quota was consumed, the operation may proceed.</li>
 *   <li>{@code allowed = false} — quota exhausted; {@link #getRetryAfter()} returns the earliest
 *       time at which the most restrictive exceeded window resets.</li>
 * </ul>
 */
@Getter
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public class QuotaResult
{
    private final boolean allowed;

    /** Non-null only when {@code allowed == false}. */
    private final OffsetDateTime retryAfter;

    public static QuotaResult allowed()
    {
        return new QuotaResult(true, null);
    }

    public static QuotaResult denied(OffsetDateTime retryAfter)
    {
        return new QuotaResult(false, retryAfter);
    }
}

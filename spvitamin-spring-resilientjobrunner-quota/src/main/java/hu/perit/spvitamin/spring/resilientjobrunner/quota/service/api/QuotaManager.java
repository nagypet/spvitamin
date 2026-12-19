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

package hu.perit.spvitamin.spring.resilientjobrunner.quota.service.api;

import hu.perit.spvitamin.spring.resilientjobrunner.quota.model.QuotaConfig;
import hu.perit.spvitamin.spring.resilientjobrunner.quota.model.QuotaResult;

/**
 * Checks and atomically consumes quota for a named key across all configured windows.
 *
 * <p>All window checks and increments happen within a single DB transaction with
 * pessimistic write locks so concurrent callers serialise safely.
 */
public interface QuotaManager
{
    /**
     * Attempts to consume one unit of quota for {@code quotaKey}.
     *
     * <p>If <em>every</em> window in {@code config} has remaining capacity, all counters are
     * incremented and {@link QuotaResult#allowed()} is returned. If <em>any</em> window is
     * exhausted, no counter is modified and {@link QuotaResult#denied(java.time.OffsetDateTime)}
     * is returned with {@code retryAfter} = the reset time of the most restrictive exceeded window.
     *
     * @param quotaKey a logical key identifying the rate-limited resource
     *                 (e.g. {@code "gmail-outbox"} or {@code "gmail:example.com"})
     * @param config   the quota windows to enforce
     * @return the result of the consume attempt
     */
    QuotaResult tryConsume(String quotaKey, QuotaConfig config);
}

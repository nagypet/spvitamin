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

package hu.perit.spvitamin.spring.resilientjobrunner.quota.processor;

import hu.perit.spvitamin.spring.config.SpringContext;
import hu.perit.spvitamin.spring.resilientjobrunner.AbstractProcessor;
import hu.perit.spvitamin.spring.resilientjobrunner.ProcessorType;
import hu.perit.spvitamin.spring.resilientjobrunner.config.ResilientJobProperties;
import hu.perit.spvitamin.spring.resilientjobrunner.db.entity.ResilientJobEntity;
import hu.perit.spvitamin.spring.resilientjobrunner.quota.exception.QuotaExceededException;
import hu.perit.spvitamin.spring.resilientjobrunner.quota.model.QuotaConfig;
import hu.perit.spvitamin.spring.resilientjobrunner.quota.model.QuotaResult;
import hu.perit.spvitamin.spring.resilientjobrunner.quota.service.api.QuotaManager;

/**
 * Extension of {@link AbstractProcessor} that checks a quota before executing the job.
 *
 * <p>Subclasses implement three methods instead of one:
 * <ul>
 *   <li>{@link #getQuotaKey(ResilientJobEntity)} — the logical rate-limit key
 *       (e.g. {@code "gmail-outbox"}).</li>
 *   <li>{@link #getQuotaConfig()} — the window/limit configuration.</li>
 *   <li>{@link #doProcessJob(ResilientJobEntity)} — the actual processing logic.</li>
 * </ul>
 *
 * <p>When quota is exhausted a {@link QuotaExceededException} is thrown. Because this exception
 * implements {@link hu.perit.spvitamin.spring.resilientjobrunner.RetryTimeOverride}, the
 * {@code BJob} schedules the retry exactly at the quota window reset time (not exponential
 * backoff). The exception is both <em>retryable</em> and <em>item-related</em>, so the batch
 * continues and all remaining jobs in the same poll cycle are also rescheduled.
 */
public abstract class QuotaAwareAbstractProcessor extends AbstractProcessor
{
    protected QuotaAwareAbstractProcessor(ProcessorType processorType, ResilientJobProperties properties)
    {
        super(processorType, properties);
    }


    /**
     * Returns the quota key for the given job entity.
     * Typical implementations return a constant (e.g. {@code "gmail-outbox"}) or extract
     * something from the entity parameters (e.g. the recipient domain).
     */
    protected abstract String getQuotaKey(ResilientJobEntity entity);

    /**
     * Returns the quota window configuration. Called once per job execution.
     * Implementations may return a cached/static instance.
     */
    protected abstract QuotaConfig getQuotaConfig();

    /**
     * The actual job processing logic. Called only when quota has been successfully consumed.
     */
    protected abstract void doProcessJob(ResilientJobEntity entity) throws Exception;


    /**
     * Sealed implementation: checks quota, then delegates to {@link #doProcessJob}.
     * Do not override — override {@link #doProcessJob} instead.
     */
    @Override
    public final void processJob(ResilientJobEntity entity) throws Exception
    {
        QuotaManager quotaManager = SpringContext.getBean(QuotaManager.class);
        String quotaKey = getQuotaKey(entity);
        QuotaResult result = quotaManager.tryConsume(quotaKey, getQuotaConfig());

        if (!result.isAllowed())
        {
            throw new QuotaExceededException(quotaKey, result.getRetryAfter());
        }

        doProcessJob(entity);
    }


    /**
     * {@link QuotaExceededException} is retryable so the job is rescheduled
     * (at the quota window reset time via {@link RetryTimeOverride}).
     */
    @Override
    public boolean isRetryableException(Throwable e)
    {
        if (e instanceof QuotaExceededException)
        {
            return true;
        }
        return super.isRetryableException(e);
    }


    /**
     * {@link QuotaExceededException} is item-related so the batch is NOT interrupted —
     * all remaining jobs in the same poll cycle are also rescheduled without stopping.
     */
    @Override
    public boolean isItemRelatedException(Throwable e)
    {
        if (e instanceof QuotaExceededException)
        {
            return true;
        }
        return super.isItemRelatedException(e);
    }
}

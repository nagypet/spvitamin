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

package hu.perit.spvitamin.spring.resilientjobrunner.saga;

import hu.perit.spvitamin.core.StackTracer;
import hu.perit.spvitamin.spring.config.SpringContext;
import hu.perit.spvitamin.spring.resilientjobrunner.AbstractProcessor;
import hu.perit.spvitamin.spring.resilientjobrunner.ProcessorType;
import hu.perit.spvitamin.spring.resilientjobrunner.config.ResilientJobProperties;
import hu.perit.spvitamin.spring.resilientjobrunner.db.entity.ResilientJobEntity;
import lombok.extern.slf4j.Slf4j;

/**
 * Processor for saga jobs: executes the saga registered for this processor type, and compensates it when the job
 * has finally failed.
 */
@Slf4j
public abstract class AbstractSagaProcessor extends AbstractProcessor
{
    protected AbstractSagaProcessor(ProcessorType processorType, ResilientJobProperties properties)
    {
        super(processorType, properties);
    }


    /**
     * Called after the compensation, when the job has finally failed. Exceptions of the compensation are logged and
     * do not prevent this call.
     */
    protected abstract void onSagaError(ResilientJobEntity entity, Exception e);


    @Override
    public final void processJob(ResilientJobEntity entity) throws Exception
    {
        SpringContext.getBean(SagaExecutor.class).execute(entity);
    }


    @Override
    public final void onError(ResilientJobEntity entity, Exception e)
    {
        try
        {
            SpringContext.getBean(SagaExecutor.class).compensate(entity);
        }
        catch (Exception ce)
        {
            log.error("Saga compensation failed for job {}: {}", entity.getId(), StackTracer.toString(ce));
        }

        onSagaError(entity, e);
    }
}

package hu.perit.spvitamin.spring.resilientjobrunner.saga;

import hu.perit.spvitamin.core.saga.SagaRunner;
import hu.perit.spvitamin.core.typehelpers.IntUtils;
import hu.perit.spvitamin.spring.resilientjobrunner.db.entity.ResilientJobEntity;
import hu.perit.spvitamin.spring.resilientjobrunner.service.api.ResilientJobParameter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@RequiredArgsConstructor
@Component
public class SagaExecutor
{
    public static final String COMPENSATED_STEP = "compensated";

    private final SagaDefinitionRegistry registry;          // processorType -> SagaDefinition


    /**
     * A ResilientJob feldolgozása. Megszakítás után onnan folytatódik, ahol abbamaradt.
     * Bármely lépés hibája kivételként száll fel -> a ResilientJobRunner retry-ol -> újra hívódik.
     * A hibánál nincs kompenzáció; azt a job végleges hibájakor a {@link #compensate} végzi.
     */
    public <P extends ResilientJobParameter, C extends ResilientJobParameter> void execute(ResilientJobEntity job) throws Exception
    {
        SagaDefinition<P, C> saga = registry.get(job.getProcessorType());

        C context = saga.loadContext(job.getSagaContext(), IntUtils.get(job.getSagaContextVersion()));
        P parameter = saga.loadParameter(job.getParameters(), IntUtils.get(job.getParameterVersion()));

        // KRITIKUS: minden lépés után önálló tranzakcióban commitolunk,
        // hogy a haladás túléljen egy későbbi lépés hibáját.
        SagaRunner<P, C> runner = new SagaRunner<>(
                saga.steps(),
                (ctx, stepName) -> persistContext(saga, job, ctx, stepName)
        );

        runner.execute(parameter, context);

        log.info("Saga completed for job {}", job.getId());
    }


    /**
     * A job végleges hibájakor visszavonja a context szerint elkészült lépéseket fordított sorrendben,
     * majd elmenti a kompenzáció utáni contextet.
     */
    public <P extends ResilientJobParameter, C extends ResilientJobParameter> void compensate(ResilientJobEntity job)
    {
        SagaDefinition<P, C> saga = registry.get(job.getProcessorType());

        C context = saga.loadContext(job.getSagaContext(), IntUtils.get(job.getSagaContextVersion()));
        P parameter = saga.loadParameter(job.getParameters(), IntUtils.get(job.getParameterVersion()));

        new SagaRunner<>(saga.steps()).compensate(parameter, context);
        persistContext(saga, job, context, COMPENSATED_STEP);

        log.info("Saga compensated for job {}", job.getId());
    }


    private static <P extends ResilientJobParameter, C extends ResilientJobParameter> void persistContext(SagaDefinition<P, C> saga, ResilientJobEntity job, C context, String stepName)
    {
        saga.persistContext(job.getId(), context, stepName);

        // The DB is updated by a bulk update, so the entity is kept in sync here; compensate() relies on it.
        job.setSagaContext(context.toJson());
        job.setSagaContextVersion(context.getVersion());
        job.setSagaLastStep(stepName);
    }
}

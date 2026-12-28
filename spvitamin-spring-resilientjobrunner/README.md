# spvitamin-spring-resilientjobrunner

<!-- TOC -->
* [spvitamin-spring-resilientjobrunner](#spvitamin-spring-resilientjobrunner)
  * [What is this?](#what-is-this)
  * [When to use](#when-to-use)
  * [High-level architecture](#high-level-architecture)
  * [Core APIs (from this module)](#core-apis-from-this-module)
  * [Installation](#installation)
  * [Configuration](#configuration)
  * [Implementing the persistence side](#implementing-the-persistence-side)
  * [Job parameters](#job-parameters)
  * [Enqueueing jobs](#enqueueing-jobs)
  * [Implementing a processor](#implementing-a-processor)
  * [How processing runs](#how-processing-runs)
  * [Retry and back-off](#retry-and-back-off)
  * [Exception classification cheat sheet](#exception-classification-cheat-sheet)
  * [Idempotency: the operationId](#idempotency-the-operationid)
  * [Multi-step jobs: sagas](#multi-step-jobs-sagas)
  * [Rate limiting (quota module)](#rate-limiting-quota-module)
  * [Observability](#observability)
  * [Tips and best practices](#tips-and-best-practices)
  * [Troubleshooting](#troubleshooting)
  * [Minimal checklist to integrate](#minimal-checklist-to-integrate)
  * [License](#license)
<!-- TOC -->

## What is this?

`spvitamin-spring-resilientjobrunner` is a small Spring component for reliably processing background jobs stored in a
database table.

It repeatedly polls for new jobs and processes them in parallel worker threads with:

- retry with exponential back-off, driven by exception classification and a per-job-type retry window,
- automatic recovery of jobs stuck in `IN_PROGRESS` (e.g. after a crash),
- de-duplication of identical jobs that are still pending,
- a stable per-job `operationId` that can be used as an idempotency key towards external systems,
- durable multi-step processing (sagas) that resumes at the last completed step after a failure,
- plug-in processors you implement per job type.

The JPA entity, repository and data service are part of the module; a project only has to register the module's DB
package, create the table and implement its processors.

---

## When to use

Use this component if you need to:

- enqueue tasks into a DB table and process them asynchronously,
- ensure tasks survive restarts and temporary outages,
- classify exceptions into retryable/non-retryable and item-related/non-item-related,
- run processors in parallel with safe retries and idempotent behavior.

If you already have a full-fledged queue/broker (Kafka, RabbitMQ, etc.), you might not need this. If your system is
DB-centric and you want a light, Spring-native job runner, this fits well.

---

## High-level architecture

- The module ships a ready-made JPA entity (`ResilientJobEntity`), repository (`ResilientJobRepo`) and data service
  (`ResilientJobEntityServiceImpl`). Your project registers the module's DB package with its persistence unit and
  optionally overrides the table/sequence names via `META-INF/orm.xml`.
- You implement one `AbstractProcessor` subclass per job type, containing your domain logic and error hook.
- You configure job types in `application.yml` under `resilient-jobs.*` (ID, processor class, thread pool size,
  polling interval, retry settings, exception classification).
- The module's internal `BJobProcessor` starts one scheduled polling task per job type. Each poll:
    - resets jobs stuck in `IN_PROGRESS` longer than `processing-timeout` back to `CREATED`,
    - fetches batches of due `CREATED` jobs and executes them in parallel via a `BatchExecutor`.

Status lifecycle (`ResilientJobStatus`, stored as an integer):

| Status        | Value | Meaning                                                              |
|---------------|-------|----------------------------------------------------------------------|
| `CREATED`     | 0     | Waiting for (re)processing, possibly not before `nextRetryTimestamp` |
| `IN_PROGRESS` | 10    | Picked up by a worker                                                |
| `DONE`        | 20    | Not used by the runner: successful jobs are deleted                  |
| `ERROR`       | 30    | Permanently failed, `onError` has been called                        |

- `CREATED` → picked for execution → `IN_PROGRESS`
- Success → the row is **deleted**.
- Failure → back to `CREATED` with a `nextRetryTimestamp`, or `ERROR` (see [Retry and back-off](#retry-and-back-off)).

---

## Core APIs (from this module)

- `ResilientJobEntity` — `@Entity`, default table `resilient_job`, default sequence `resilient_job_seq` (generator name
  `resilient_job_generator`). Column names are exposed as `COL_*` constants.
- `ResilientJobRepo` — Spring Data repository with the batch-fetch (`SKIP LOCKED`) and state-update queries.
- `ResilientJobEntityService` / `ResilientJobEntityServiceImpl` — `@Service` with the data operations
  (`createNew`, `getNextBatchAndSetInProgressState`, `saveError`, `deleteById`, `persistSagaContext`, ...).
- `AbstractProcessor` — base class of your processors.
- `ResilientJobParameter`, `SimpleResilientJobParameter` — job parameter base classes (JSON + versioning).
- `ResilientJobContext` — gives access to the current job's `operationId`.
- `JobPostponedException` — thrown by a processor to reschedule the job without counting a failed attempt.
- `RetryTimeOverride` — interface for exceptions that dictate the exact retry time.
- `saga.AbstractSagaProcessor`, `saga.SagaDefinition`, `saga.SagaExecutor`, `saga.SagaDefinitionRegistry` — durable
  multi-step jobs (together with
  `SagaStep` and `SagaRunner` from `spvitamin-core`).

```java
@Getter
@RequiredArgsConstructor
public abstract class AbstractProcessor
{
    private final ProcessorType processorType;
    private final ResilientJobProperties properties;

    public abstract void processJob(ResilientJobEntity entity) throws Exception;

    public abstract void onError(ResilientJobEntity entity, Exception e);

    public boolean isRetryableException(Throwable e)
    {
        return ExceptionHelper.isRetryableException(e, this.properties.getRetryableExceptions());
    }

    public boolean isItemRelatedException(Throwable e)
    {
        return ExceptionHelper.isItemRelatedException(e, this.properties.getItemRelatedExceptions());
    }
}
```

`isRetryableException` and `isItemRelatedException` can be overridden to classify exceptions in code instead of (or
in addition to) configuration.

---

## Installation

1) Add the module dependency (Gradle):

```
implementation project(':spvitamin-spring-resilientjobrunner')
```

2) Make sure the module's Spring components are picked up. The module has no auto-configuration, so its package must
   be covered by component scanning, e.g.:

```java
@SpringBootApplication
@ComponentScan(basePackages = {"com.example", "hu.perit"})
public class YourApplication { }
```

`@EnableScheduling` is **not** required: the runner uses its own `ScheduledExecutorService`.

---

## Configuration

Define your job types under the root `resilient-jobs` property. Each entry has a unique name and maps to
`ResilientJobProperties`:

```yaml
resilient-jobs:
  email-processor:
    id: 10
    processor-class: com.example.EmailProcessor
    thread-pool-size: 3
    polling-interval: 5s
    retry-timeout: 24h
    processing-timeout: 5m
    initial-retry-delay: 5s
    max-retry-delay: 5m
    retryable-exceptions:
      - "feign.RetryableException"
      - "feign.FeignException$ServiceUnavailable"
      - "java.net.SocketTimeoutException: read timed out"
    item-related-exceptions:
      - "jakarta.mail.internet.AddressException"
      - "hu.perit.spvitamin.spring.exception.InvalidInputException"
```

| Property                  | Default   | Description                                                                                           |
|---------------------------|-----------|-------------------------------------------------------------------------------------------------------|
| `id`                      | required  | Job type ID persisted in the `processor` column. Must be stable and unique.                           |
| `processor-class`         | required  | FQN of your `AbstractProcessor` implementation.                                                       |
| `thread-pool-size`        | `10`      | Parallel workers for this job type.                                                                   |
| `polling-interval`        | `10s`     | Delay between two polls of this job type.                                                             |
| `retry-timeout`           | `24h`     | Retry window, measured from the first processing attempt. No retry is scheduled beyond it.           |
| `processing-timeout`      | `5m`      | A job in `IN_PROGRESS` longer than this is considered stuck and reset to `CREATED`.                   |
| `initial-retry-delay`     | `5s`      | First back-off delay.                                                                                 |
| `max-retry-delay`         | `5m`      | Upper limit of the back-off delay.                                                                    |
| `retry-delays`            | empty     | Fixed retry schedule, e.g. `1m, 5m, 15m, 60m`. Replaces the back-off and `retry-timeout`.             |
| `context-decorator-tag`   | `batchId` | Log4j `ThreadContext` key under which the job type name is put during processing.                    |
| `retryable-exceptions`    | empty     | Exception specifications treated as retryable.                                                        |
| `item-related-exceptions` | empty     | Exception specifications treated as item-related (the batch continues).                               |

Exception specifications:

- `fully.qualified.ExceptionClass` — matches the exception or any exception in its cause chain.
- `fully.qualified.ExceptionClass: message` — additionally requires the message to match.

The `processing-timeout` must be longer than the longest expected `processJob` run, otherwise a job that is still
running will be reset and picked up a second time.

---

## Implementing the persistence side

The entity, repository and data service are provided by this module. No project-side classes are needed.

1) Register the module's DB package with your persistence unit

Java annotations require compile-time constants, so use the `String` constant provided by the module:

```java
import static hu.perit.spvitamin.spring.resilientjobrunner.config.Constants.RESILIENT_JOB_RUNNER_DB_PACKAGE;

@EnableJpaRepositories(basePackages = {MyDbConfig.PACKAGE, RESILIENT_JOB_RUNNER_DB_PACKAGE},
        entityManagerFactoryRef = MyDbConfig.ENTITY_MANAGER_FACTORY,
        transactionManagerRef = MyDbConfig.TRANSACTION_MANAGER)
public class MyDbConfig
{
    static final String PACKAGE = "com.example.db";

    @Bean
    public LocalContainerEntityManagerFactoryBean entityManagerFactory(EntityManagerFactoryBuilder builder, DataSource dataSource)
    {
        return builder.dataSource(dataSource)
                .packages(PACKAGE, RESILIENT_JOB_RUNNER_DB_PACKAGE)
                ...
                .build();
    }
}
```

2) Override table, schema and sequence (optional) in `src/main/resources/META-INF/orm.xml`

The defaults are table `resilient_job` and sequence `resilient_job_seq`, without schema. Hibernate merges `orm.xml`
with the annotations, so only the overridden elements need to be listed. The `sequence-generator` name must be
`resilient_job_generator`, otherwise a new, unused generator is defined instead of overriding the existing one.

```xml
<?xml version="1.0" encoding="UTF-8"?>
<entity-mappings xmlns="https://jakarta.ee/xml/ns/persistence/orm"
                 xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                 xsi:schemaLocation="https://jakarta.ee/xml/ns/persistence/orm
                                     https://jakarta.ee/xml/ns/persistence/orm/orm_3_1.xsd"
                 version="3.1">

    <entity class="hu.perit.spvitamin.spring.resilientjobrunner.db.entity.ResilientJobEntity">
        <table name="job" schema="my_schema"/>
        <sequence-generator name="resilient_job_generator" sequence-name="job_seq" schema="my_schema" allocation-size="1"/>
    </entity>

</entity-mappings>
```

3) Create the sequence, table and indexes with Liquibase

The changelog below creates everything with the default names (`resilient_job`, `resilient_job_seq`). If you override
the table/sequence name or schema in `orm.xml`, change `tableName`, `sequenceName` and `schemaName` accordingly
(replace `my_schema` with your schema, or remove the `schemaName` lines if you use the default schema). Keep the index
name prefix in line with your table name.

```yaml
databaseChangeLog:
  - changeSet:
      id: resilient-job-1
      author: spvitamin
      objectQuotingStrategy: QUOTE_ONLY_RESERVED_WORDS
      changes:
        - createSequence:
            schemaName: my_schema
            sequenceName: resilient_job_seq
            startValue: 1
            incrementBy: 1
  - changeSet:
      id: resilient-job-2
      author: spvitamin
      objectQuotingStrategy: QUOTE_ONLY_RESERVED_WORDS
      changes:
        - createTable:
            schemaName: my_schema
            tableName: resilient_job
            columns:
              - column:
                  name: id
                  type: BIGINT
                  constraints:
                    nullable: false
                    primaryKey: true
                    primaryKeyName: pk_resilient_job
              - column:
                  name: creation_timestamp
                  type: DATETIME
              - column:
                  name: status
                  type: BIGINT
                  constraints:
                    nullable: false
              - column:
                  name: processor
                  type: BIGINT
                  constraints:
                    nullable: false
              - column:
                  name: parameter_version
                  type: INT
                  constraints:
                    nullable: false
              - column:
                  name: parameters
                  type: TEXT
                  constraints:
                    nullable: false
              - column:
                  name: processing_first_started_timestamp
                  type: DATETIME
              - column:
                  name: processing_last_started_timestamp
                  type: DATETIME
              - column:
                  name: next_retry_timestamp
                  type: DATETIME
              - column:
                  name: error_text
                  type: TEXT
              - column:
                  name: retry_count
                  type: BIGINT
              - column:
                  name: parameter_hash
                  type: VARCHAR(50)
                  constraints:
                    nullable: false
              - column:
                  name: saga_context
                  type: TEXT
              - column:
                  name: saga_context_version
                  type: INT
              - column:
                  name: last_step
                  type: VARCHAR(255)
              - column:
                  name: operation_id
                  type: UUID
  - changeSet:
      id: resilient-job-3
      author: spvitamin
      objectQuotingStrategy: QUOTE_ONLY_RESERVED_WORDS
      changes:
        - createIndex:
            schemaName: my_schema
            tableName: resilient_job
            indexName: ix_resilient_job_01
            columns:
              - column:
                  name: creation_timestamp
        - createIndex:
            schemaName: my_schema
            tableName: resilient_job
            indexName: ix_resilient_job_02
            columns:
              - column:
                  name: status
        - createIndex:
            schemaName: my_schema
            tableName: resilient_job
            indexName: ix_resilient_job_03
            columns:
              - column:
                  name: processing_first_started_timestamp
        - createIndex:
            schemaName: my_schema
            tableName: resilient_job
            indexName: ix_resilient_job_04
            columns:
              - column:
                  name: processing_last_started_timestamp
        - createIndex:
            schemaName: my_schema
            tableName: resilient_job
            indexName: ix_resilient_job_05
            columns:
              - column:
                  name: next_retry_timestamp
        - createIndex:
            schemaName: my_schema
            tableName: resilient_job
            indexName: ix_resilient_job_06
            columns:
              - column:
                  name: parameter_hash
```

Notes:

- `status` is stored as an integer (`ResilientJobStatusConverter`), not as a string.
- The `parameter_hash` index supports the duplicate-job check in `ResilientJobEntityService.createNew()`.
- The `next_retry_timestamp` and `status` indexes support the batch-fetch query, which runs on every poll.

Column overview:

| Column                               | Field                             | Purpose                                                        |
|--------------------------------------|-----------------------------------|----------------------------------------------------------------|
| `id`                                 | `id`                              | Primary key; jobs are processed in `id` order.                 |
| `creation_timestamp`                 | `creationTimestamp`               | Enqueue time.                                                  |
| `status`                             | `status`                          | `ResilientJobStatus`.                                          |
| `processor`                          | `processorType`                   | The `id` of the job type from the configuration.               |
| `parameter_version`                  | `parameterVersion`                | Schema version of `parameters`.                                |
| `parameters`                         | `parameters`                      | Immutable job input as JSON.                                   |
| `parameter_hash`                     | `parameterHash`                   | SHA-256 of `parameters`, used for de-duplication.              |
| `processing_first_started_timestamp` | `processingFirstStartedTimestamp` | Start of the first attempt; the retry window starts here.      |
| `processing_last_started_timestamp`  | `processingLastStartedTimestamp`  | Start of the latest attempt; used to detect stuck jobs.        |
| `next_retry_timestamp`               | `nextRetryTimestamp`              | The job is not picked up before this time.                     |
| `retry_count`                        | `retryCount`                      | Number of failed or reset attempts; drives the back-off.       |
| `error_text`                         | `errorText`                       | Stack trace of the last error.                                 |
| `operation_id`                       | `operationId`                     | Stable idempotency key, see [operationId](#idempotency-the-operationid). |
| `saga_context`                       | `sagaContext`                     | Mutable saga state as JSON, see [sagas](#multi-step-jobs-sagas). |
| `saga_context_version`               | `sagaContextVersion`              | Schema version of `saga_context`.                              |
| `last_step`                          | `sagaLastStep`                    | Name of the last completed saga step (diagnostics).            |

---

### Several job tables

A module with its own database can have its own job table beside the one of the application. The application needs no
change, its default beans remain the only candidates for injection. The module needs:

1) an entity manager factory and a transaction manager for its database, both defined with
   `@Bean(defaultCandidate = false)`,
2) a sub-interface of `ResilientJobRepo`, registered with `@EnableJpaRepositories` for that entity manager factory,
3) a subclass of `ResilientJobEntityServiceImpl` using this repository. The class-level `@Qualifier` selects the
   transaction manager for the inherited `@Transactional` methods, `@Fallback` keeps the default service unambiguous:

```java
@Service
@Fallback
@Qualifier("myModuleTransactionManager")
public class MyModuleJobEntityService extends ResilientJobEntityServiceImpl
{
    public MyModuleJobEntityService(MyModuleJobRepo repo)
    {
        super(repo);
    }
}
```

4) a runner polling this table:

```java
@Bean
BJobProcessor myModuleJobProcessor(MyModuleProperties properties, MyModuleJobEntityService jobEntityService)
{
    ResilientJobCollectionProperties jobProperties = new ResilientJobCollectionProperties();
    jobProperties.setResilientJobs(properties.getResilientJobs());
    return new BJobProcessor(jobProperties, jobEntityService);
}
```

Sagas are only supported in the default job table.

---

## Job parameters

The job input is stored as JSON in `parameters`, together with its schema version in `parameter_version`. Parameter
classes extend `ResilientJobParameter`:

```java
@Getter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class SzamlazzHuParameter extends ResilientJobParameter
{
    private UUID recipientCompanyId;
    private String orderNumber;
    ...

    @Override
    public int getVersion()
    {
        return 1;
    }

    @Override
    protected Class<? extends ResilientJobParameter> getPreviousVersionClass()
    {
        return null;
    }

    @Override
    protected ResilientJobParameter migrateFrom(ResilientJobParameter previous)
    {
        return null;
    }
}
```

Reading it back in the processor:

```java
SzamlazzHuParameter parameter = ResilientJobParameter.fromJson(entity.getParameters(), entity.getParameterVersion(), SzamlazzHuParameter.class);
```

Versioning: when the structure of a parameter class changes, increase `getVersion()`, keep the old class, return it
from `getPreviousVersionClass()` and convert it in `migrateFrom()`. Jobs that were enqueued with the old version are
then migrated on read, recursively through all intermediate versions. Reading a newer version than the current class
fails.

For a single simple value, use `SimpleResilientJobParameter`:

```java
// enqueue
resilientJobEntityService.createNew(properties, SimpleResilientJobParameter.of(companyStatId));

// process
SimpleResilientJobParameter<Long> parameter = SimpleResilientJobParameter.fromJson(entity.getParameters(), Long.class);
```

For versioned JSON outside the job table (e.g. the JSON column of an entity) use `VersionedPayload` of
`spvitamin-json-time`, which embeds the version (`schema_version`) in the JSON itself. It cannot be passed to
`createNew()`: the job table has its own `parameter_version` column.

---

## Enqueueing jobs

Use `ResilientJobEntityService.createNew()`:

```java
@Service
@RequiredArgsConstructor
@Slf4j
public class ResilientJobRunnerServiceImpl implements ResilientJobRunnerService
{
    private final ResilientJobEntityService resilientJobEntityService;
    private final ResilientJobCollectionProperties resilientJobCollectionProperties;

    @Override
    public ResilientJobEntity putEmailJob(EmailData emailData)
    {
        log.info("Email job taken over for processing: {} to {}", emailData.getSubject(), emailData.getTo());
        return this.resilientJobEntityService.createNew(this.resilientJobCollectionProperties.get("email-processor"), emailData);
    }
}
```

`createNew()`:

- serializes the parameter, stores its version and SHA-256 hash,
- sets `status = CREATED`, `retryCount = 0`, `creationTimestamp = now`,
- generates a new random `operationId`,
- **de-duplicates**: if a job of the same type with the same parameter hash is still `CREATED` or `IN_PROGRESS`, no new
  row is inserted and the existing entity is returned. The check is not atomic; two concurrent calls with identical
  parameters can still create two jobs.

`createNew(properties, parameter, firstRunAt)` creates a delayed job, which is not processed before `firstRunAt`. If the
same job is already ongoing, the existing one is returned with its schedule unchanged.

`createNew()` is `@Transactional`: when called inside your business transaction, the job is only visible after that
transaction commits, and it is rolled back together with it.

---

## Implementing a processor

Create a class extending `AbstractProcessor` with a `(ProcessorType, ResilientJobProperties)` constructor. The runner
instantiates it by reflection, so it is **not** a Spring bean; obtain beans via `SpringContext.getBean(...)`.

```java
@Slf4j
public class CompanyStatProcessor extends AbstractProcessor
{
    public CompanyStatProcessor(ProcessorType processorType, ResilientJobProperties properties)
    {
        super(processorType, properties);
    }

    @Override
    public void processJob(ResilientJobEntity entity) throws Exception
    {
        SimpleResilientJobParameter<Long> parameter = SimpleResilientJobParameter.fromJson(entity.getParameters(), Long.class);
        CompanyStatService companyStatService = SpringContext.getBean(CompanyStatService.class);
        companyStatService.calculate(parameter.getData());
    }

    @Override
    public void onError(ResilientJobEntity entity, Exception e)
    {
        // Called once, when the job has finally failed (status ERROR).
    }
}
```

- `processJob` returns normally → the job is done and its row is deleted.
- `processJob` throws → the exception is classified and the job is retried or failed.
- `onError` is invoked only when the job goes to `ERROR`. Exceptions thrown from `onError` are logged and swallowed.

Register the class under `resilient-jobs.<name>.processor-class`.

---

## How processing runs

For every configured job type, `BJobProcessor` schedules a polling task with a fixed delay of `polling-interval`. One
poll:

1) Resets jobs that have been `IN_PROGRESS` for longer than `processing-timeout` (based on
   `processingLastStartedTimestamp`) back to `CREATED` and increments their `retryCount`.
2) Fetches up to 200 `CREATED` jobs of this type whose `nextRetryTimestamp` is empty or due, ordered by `id`. The rows
   are locked with `PESSIMISTIC_WRITE` + `SKIP LOCKED`, so several application instances can poll the same table
   without picking the same jobs. The fetched jobs are set to `IN_PROGRESS`; `processingFirstStartedTimestamp` is set
   on the first attempt and `processingLastStartedTimestamp` on every attempt.
3) Runs the batch on the job type's thread pool. Each job (`BJob`) calls `processJob` and handles the outcome.
4) After the batch, jobs of the batch that are still `IN_PROGRESS` (e.g. because the batch was interrupted) are reset
   to `CREATED`.
5) Continues with the next batch (jobs with a higher `id`) until there are no more due jobs, or stops if the batch was
   interrupted. Failed jobs therefore are not retried in the same poll.

---

## Retry and back-off

When `processJob` throws, `BJob` decides as follows:

- **Item-related and not retryable** → `ERROR`, `onError` is called, the batch continues.
- **Otherwise** (retryable, or unknown) → the next retry time is calculated:
    - if the exception implements `RetryTimeOverride`, its `getRetryAfter()` is used,
    - otherwise exponential back-off: `initial-retry-delay * 2^retryCount`, capped at `max-retry-delay`
      (with the defaults: 5s, 10s, 20s, 40s, ... 5m).

  If the next retry time is still within `processingFirstStartedTimestamp + retry-timeout`, the job goes back to
  `CREATED` with `nextRetryTimestamp` set and `retryCount` incremented. Otherwise it goes to `ERROR` and `onError` is
  called.

  If the exception is **retryable and not item-related** (typically an infrastructure outage), the job is saved for
  retry **and the whole batch is interrupted**, so the runner doesn't run through all remaining jobs against a broken
  dependency. The remaining jobs are reset to `CREATED` and picked up by the next poll.

### Fixed retry schedule

With `retry-delays` the waiting times are given explicitly instead of the exponential back-off:

```yaml
retry-delays: 1m, 5m, 15m, 60m
```

The nth retry waits for the nth delay. After the last one fails, the job goes to `ERROR` and `onError` is called.
`initial-retry-delay`, `max-retry-delay` and `retry-timeout` are ignored in this case. Resets of stuck jobs increment
`retryCount` as well, so they also use up a delay.

### Postponing a job

If the job cannot run right now, but nothing went wrong, throw `JobPostponedException`:

```java
throw new JobPostponedException("Daily limit reached", nextMidnight);
```

The job goes back to `CREATED` with `nextRetryTimestamp` set. `retryCount` and `error_text` remain unchanged,
`retry-timeout` is not checked, no stack trace is logged, and the batch continues. The number of postponements is not
limited.

If the job has already failed before, `retry-timeout` is still measured from its first attempt, so the waiting time counts
at the next failure. Use `retry-delays` if this is not desired.

### Explicit retry time

`RetryTimeOverride` lets an exception schedule the retry precisely, e.g. at the end of a rate-limit window:

```java
public class QuotaExceededException extends RuntimeException implements RetryTimeOverride
{
    private final OffsetDateTime retryAfter;

    @Override
    public OffsetDateTime getRetryAfter()
    {
        return retryAfter;
    }
}
```

---

## Exception classification cheat sheet

| Retryable | Item-related | Result                                                                          |
|-----------|--------------|---------------------------------------------------------------------------------|
| yes       | no           | Retry with back-off **and interrupt the batch** (infrastructure problem).       |
| yes       | yes          | Retry with back-off, the batch continues.                                       |
| no        | yes          | `ERROR` + `onError`, the batch continues.                                       |
| no        | no (unknown) | Retry with back-off, the batch continues.                                       |

In all retry cases the job goes to `ERROR` + `onError` once the retry window (`retry-timeout`) is exhausted.

Classification is configured with `retryable-exceptions` and `item-related-exceptions`, or in code by overriding
`isRetryableException` / `isItemRelatedException` in the processor. Matching covers the whole cause chain.

---

## Idempotency: the operationId

A job can be executed more than once even if it eventually succeeds:

- `processJob` succeeded, but deleting the row failed — the job stays `IN_PROGRESS`, is reset after
  `processing-timeout` and runs again;
- the application crashed during `processJob`;
- `processJob` ran longer than `processing-timeout` and was picked up again;
- a retryable error occurred after some side effects had already happened.

Processors therefore must be idempotent. For side effects in **external systems**, the module provides the
`operationId`:

- `createNew()` generates a random UUID and stores it in `operation_id`.
- It stays the same for all attempts of the job.
- Before calling `processJob`, the runner binds it to the SLF4J MDC (key `operationId`) via `ResilientJobContext`. It
  is available during `processJob` and `onError`, anywhere in the call stack, without passing it as a parameter. Since
  it is stored in the MDC, it is also propagated to child threads by `AsyncContext` / `ContextReplicator`.

```java
UUID operationId = ResilientJobContext.getOperationId().orElseThrow();
```

Pass it to the external system as idempotency key, or use it to identify resources that the job reserves. Example
from `EmailImporterServiceImpl` in mebil-service, where an invoice import reserves storage quota, archives the invoice
and then commits the reservation:

```java
// processJob path
UUID operationId = ResilientJobContext.getOperationId().orElseThrow();
this.usageLimitService.checkAndReserveInvoiceSubmissionThrow(operationId, resolvedCompanyId, 1L, pdfContent.getFileSize());

archiveSingleInvoice(attachmentLogEntity, pdfContent, finalMetadata);
this.usageLimitService.commitStorageReservation(operationId);
```

```java
// error path
UUID operationId = ResilientJobContext.getOperationId().orElseThrow();
this.usageLimitService.releaseStorageReservation(operationId);
```

Because the reservation is keyed by the `operationId`, a retried attempt finds and reuses its own reservation instead
of reserving the quota a second time.

In unit tests, mock the static accessor:

```java
try (MockedStatic<ResilientJobContext> ctx = Mockito.mockStatic(ResilientJobContext.class))
{
    ctx.when(ResilientJobContext::getOperationId).thenReturn(Optional.of(UUID.randomUUID()));
    ...
}
```

`ResilientJobContext.getOperationId()` is empty outside of job execution, and for rows created before the
`operation_id` column existed.

---

## Multi-step jobs: sagas

Some jobs consist of several steps with side effects in different systems, e.g. *create an invoice in an external
service → archive the PDF in a DMS → store the metadata in the DB*. If step 3 fails, a plain retry would repeat steps 1
and 2. The saga support persists the progress after every step, so a retry resumes after the last completed step.

The saga state is stored in three columns of the job row:

| Field                | Column                 | Content                                                                         |
|----------------------|------------------------|---------------------------------------------------------------------------------|
| `sagaContext`        | `saga_context`         | The **mutable** state accumulated by the steps, as JSON. `parameters` stays immutable. |
| `sagaContextVersion` | `saga_context_version` | Schema version of the context class, used for migration on read.                |
| `sagaLastStep`       | `last_step`            | Simple class name of the last completed step. For diagnostics only.             |

All three are `null` until the first step completes. They are written by
`ResilientJobEntityService.persistSagaContext()`, which runs in its **own transaction** (`REQUIRES_NEW`), so the progress
is committed even if a later step fails and the surrounding transaction is rolled back.

Building blocks:

- `SagaStep<P, C>` (`spvitamin-core`) — one step:
    - `isCompleted(context)` — whether the step is already done according to the persisted context (fast skip),
    - `reconcile(parameter, context)` — optional: asks the external system whether the side effect already happened
      (e.g. the call succeeded but the context could not be saved); if so, updates the context and returns `true`,
    - `execute(parameter, context)` — performs the side effect and writes its result into the context,
    - `compensate(parameter, context)` — optional undo, see [Compensation](#compensation).
- `SagaRunner<P, C>` (`spvitamin-core`) — runs the steps in order and calls the persist callback after each one;
  `compensate(parameter, context)` undoes the completed steps.
- `SagaDefinition<P, C>` — describes one saga: processor type, ordered steps, how to load parameter and context, and
  how to persist the context. Implementations are Spring beans; `SagaDefinitionRegistry` collects them by
  `processorType()`.
- `SagaExecutor` — loads the definition for the job's processor type, deserializes `parameters` and `saga_context`,
  and runs (`execute`) or compensates (`compensate`) the saga.
- `AbstractSagaProcessor` — base class of saga processors: `processJob` runs the saga, `onError` compensates it and
  then calls your `onSagaError` hook.

### Example: invoice creation via számlázz.hu (mebil-service)

Parameter (immutable input) and context (mutable state), both `ResilientJobParameter` subclasses:

```java
public class SzamlazzHuSagaContext extends ResilientJobParameter
{
    private CompanyEntity recipientCompanyEntity;
    private CompanyEntity issuerCompanyEntity;
    private SzamlazzHuCreateInvoiceResponse szamlazzHuCreateInvoiceResponse;  // set by step 1
    private Long invoiceId;                                                    // set by step 2
    private Long dmsDocumentId;                                                // set by step 2
    private Long dmsDocumentFileSize;
    private boolean metadataStored;                                            // set by step 3

    @Override
    public int getVersion()
    {
        return 1;
    }
    ...
}
```

A step uses the context both to skip itself and to pass results to the following steps:

```java
@Component
@RequiredArgsConstructor
public class SzamlazzHu02DmsStep implements SagaStep<SzamlazzHuParameter, SzamlazzHuSagaContext>
{
    @Override
    public boolean isCompleted(SzamlazzHuSagaContext ctx)
    {
        return ctx.getDmsDocumentId() != null;
    }

    @Override
    public void execute(SzamlazzHuParameter parameter, SzamlazzHuSagaContext ctx) throws IOException
    {
        ctx.setInvoiceId(this.invoiceService.getNextInvoiceId());
        try (InputStream is = this.fileStorageService.load(ctx.getSzamlazzHuCreateInvoiceResponse().getFileRef()))
        {
            DocumentInfo documentInfo = this.archiveService.archiveArtefact(...);
            ctx.setDmsDocumentId(documentInfo.getId());
            ctx.setDmsDocumentFileSize(documentInfo.getFileSize());
        }
    }
}
```

The definition wires everything together:

```java
@Component
@RequiredArgsConstructor
public class SzamlazzHuSagaDefinition implements SagaDefinition<SzamlazzHuParameter, SzamlazzHuSagaContext>
{
    private final ResilientJobCollectionProperties resilientJobCollectionProperties;
    private final SzamlazzHu01Step szamlazzHu01Step;
    private final SzamlazzHu02DmsStep szamlazzHu02DmsStep;
    private final SzamlazzHu03DbStep szamlazzHu03DbStep;
    private final ResilientJobEntityService resilientJobEntityService;

    @Override
    public Long processorType()
    {
        return this.resilientJobCollectionProperties.get("szamlazz-hu-processor").getId();
    }

    @Override
    public SzamlazzHuParameter loadParameter(String parametersJson, int parameterVersion)
    {
        return SzamlazzHuParameter.fromJson(parametersJson, parameterVersion, SzamlazzHuParameter.class);
    }

    @Override
    public SzamlazzHuSagaContext loadContext(String contextJson, int contextVersion)
    {
        if (contextJson == null)
        {
            return new SzamlazzHuSagaContext();   // first attempt: no context yet
        }
        return SzamlazzHuSagaContext.fromJson(contextJson, contextVersion, SzamlazzHuSagaContext.class);
    }

    @Override
    public List<SagaStep<SzamlazzHuParameter, SzamlazzHuSagaContext>> steps()
    {
        return List.of(szamlazzHu01Step, szamlazzHu02DmsStep, szamlazzHu03DbStep);
    }

    @Override
    public void persistContext(Long jobId, SzamlazzHuSagaContext context, String lastStep)
    {
        this.resilientJobEntityService.persistSagaContext(jobId, context.toJson(), context.getVersion(), lastStep);
    }
}
```

The processor extends `AbstractSagaProcessor` and only implements the final-failure hook:

```java
public class SzamlazzHuProcessor extends AbstractSagaProcessor
{
    public SzamlazzHuProcessor(ProcessorType processorType, ResilientJobProperties properties)
    {
        super(processorType, properties);
    }

    @Override
    protected void onSagaError(ResilientJobEntity entity, Exception e)
    {
        DebugEmail debugEmail = SpringContext.getBean(DebugEmail.class);
        debugEmail.sendAdminAlertEmailResilientJob(entity.getId(), entity.getParameters(), StackTracer.toString(e));
    }
}
```

The job is enqueued like any other job: `resilientJobEntityService.createNew(properties.get("szamlazz-hu-processor"), parameter)`.

Run sequence when step 3 fails with a retryable error:

1) Attempt 1: step 1 runs → context persisted (`last_step = SzamlazzHu01Step`); step 2 runs → context persisted
   (`last_step = SzamlazzHu02DmsStep`); step 3 throws → the job is scheduled for retry.
2) Attempt 2: the context is loaded from `saga_context`; steps 1 and 2 report `isCompleted() == true` and are skipped;
   step 3 runs; the saga completes and the job row is deleted.

Guidelines:

- `loadContext` must handle `contextJson == null` (first attempt) by returning an empty context.
- `isCompleted` must only depend on data that the step itself writes into the context.
- A step can still be executed twice if its side effect happened but persisting the context failed. Make the side
  effect idempotent (e.g. with the `operationId`), or implement `reconcile` to detect it.
- The context class is versioned like a parameter (`getVersion`, `getPreviousVersionClass`, `migrateFrom`), because a
  job may be resumed by a newer application version. It must be JSON-serializable; keep it small.

### Compensation

A failed step does **not** trigger compensation, because the runner may still retry the job, and the retry continues
from the persisted context. Compensation happens only when the job has **finally** failed, i.e. when the runner calls
`onError`:

- the exception is item-related and not retryable, or
- the retry window (`retry-timeout`) is exhausted.

`AbstractSagaProcessor.onError` then calls `SagaExecutor.compensate(entity)`, which

1) loads the context from the job,
2) calls `compensate()` in reverse order on every step whose `isCompleted(context)` is `true`,
3) persists the context with `last_step = "compensated"`,

and finally calls your `onSagaError` hook. Exceptions thrown by a step's `compensate()` are logged and the remaining
steps are still compensated. An exception of the whole compensation is logged as well and does not prevent
`onSagaError`. There is no retry of a failed compensation.

Compensation does not run when a job is reset because of `processing-timeout`, since that is not a final failure.

A `compensate()` implementation must undo the side effect **and** clear the step's result in the context, so that
`isCompleted()` returns `false` afterwards. This way, if a failed job is manually set back to `CREATED`, the compensated
steps are executed again instead of being skipped. Illustrative example for the DMS step:

```java
@Override
public void compensate(SzamlazzHuParameter parameter, SzamlazzHuSagaContext ctx)
{
    if (ctx.getDmsDocumentId() != null)
    {
        this.archiveService.deleteDocument(ctx.getDmsDocumentId());
        ctx.setDmsDocumentId(null);
        ctx.setDmsDocumentFileSize(null);
    }
}
```

The számlázz.hu saga currently does not implement compensation; its steps use the default no-op.

If you write a saga processor without `AbstractSagaProcessor`, call `SagaExecutor.compensate(entity)` from your
`onError` yourself.

In-memory sagas (`new SagaRunner<>(steps)` without persist callback, no job runner involved) behave differently: there
is no retry, so a failing step immediately compensates the steps completed so far.

---

## Rate limiting (quota module)

The separate module `spvitamin-spring-resilientjobrunner-quota` adds DB-backed rate limiting (e.g. max. N e-mails per
minute/hour/day) on top of this runner. Its `QuotaAwareAbstractProcessor` throws a `QuotaExceededException`
(implementing `RetryTimeOverride`) when the quota is exhausted, so the job is rescheduled exactly to the end of the
quota window. See its README for details.

---

## Observability

- Log lines of a poll carry the job type name in the Log4j `ThreadContext` under the key `context-decorator-tag`
  (default `batchId`); log lines of a job additionally carry the trace id `<job type name>-<job id>` (e.g.
  `email-processor-4711`) under `traceId`. Add e.g. `%X{batchId} %X{traceId}` to your log pattern.
- During `processJob` / `onError`, the MDC contains `operationId`; add `%X{operationId}` to your log pattern to see it.
- Every attempt logs the job id, the retry count, the remaining retry window and the delay until the next retry.
- In the DB:
    - `error_text` holds the stack trace of the last error,
    - `retry_count`, `processing_first_started_timestamp`, `processing_last_started_timestamp` and
      `next_retry_timestamp` show the retry history,
    - `last_step` shows how far a saga got,
    - `status = 30` (`ERROR`) rows are the permanently failed jobs; they are not deleted automatically.

---

## Tips and best practices

- Make `processJob` idempotent; use the `operationId` for external side effects.
- Keep job parameters small but sufficient (e.g. stable business keys rather than whole documents).
- Version parameter and saga context classes and provide migrations when they change.
- Set `processing-timeout` comfortably above the longest expected processing time.
- Design the exception lists carefully. Overly broad retryable lists delay detection of item problems; overly broad
  item-related lists fail jobs prematurely. Unknown exceptions are retried.
- Use separate job types (with separate thread pools) for workloads with different characteristics.
- Monitor and clean up `ERROR` rows.

---

## Troubleshooting

- **Jobs never start**: check that `resilient-jobs` is loaded (the job types are logged at startup, otherwise
  `Resilient jobs properties are missing!` is logged), that the module's package is component-scanned, and that
  `processor-class` is correct and has a `(ProcessorType, ResilientJobProperties)` constructor.
- **`Not a managed type: ResilientJobEntity`**: the module's DB package is missing from `@EnableJpaRepositories` or
  from `EntityManagerFactoryBuilder.packages()`.
- **Wrong table/sequence used**: check `META-INF/orm.xml`; the generator name must be `resilient_job_generator`.
- **Jobs stuck in `IN_PROGRESS`**: they are reset after `processing-timeout`; check the setting and the
  `processing_last_started_timestamp` of the rows.
- **Job seems not to be retried**: check `next_retry_timestamp`; the job is not picked up before it.
- **Immediate `ERROR`**: the exception is classified as item-related and not retryable, or the retry window
  (`retry-timeout`) is already exhausted.
- **A job was executed twice**: see [Idempotency](#idempotency-the-operationid).
- **New job was not created**: an identical job (same type and parameters) is still `CREATED` or `IN_PROGRESS`.

---

## Minimal checklist to integrate

- [ ] Add the module dependency and make sure `hu.perit` is component-scanned
- [ ] Add `RESILIENT_JOB_RUNNER_DB_PACKAGE` to `@EnableJpaRepositories` and `EntityManagerFactoryBuilder.packages()`
- [ ] Optionally override table/schema/sequence in `META-INF/orm.xml`
- [ ] Create the sequence, table and indexes (Liquibase)
- [ ] Implement an `AbstractProcessor` (and a parameter class) per job type
- [ ] Configure `resilient-jobs.*` (id, processor class, exceptions, retry settings)
- [ ] Enqueue jobs with `ResilientJobEntityService.createNew()`
- [ ] Monitor logs and `ERROR` rows

---

## License

Apache License, Version 2.0

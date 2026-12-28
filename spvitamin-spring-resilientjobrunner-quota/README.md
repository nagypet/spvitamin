# spvitamin-spring-resilientjobrunner-quota

Rate-limiting / quota management extension for `spvitamin-spring-resilientjobrunner`.

Allows an `AbstractProcessor` subclass to process only a configured number of jobs within a given
time window. When the quota is exhausted, deferred jobs are automatically rescheduled by the
resilient-job-runner retry mechanism — the next retry timestamp is set to exactly the end of the
quota window.

---

## How it works

1. `QuotaAwareAbstractProcessor.processJob()` calls `QuotaManager.tryConsume()` before each job.
2. `QuotaManagerImpl` atomically checks and increments counters for all configured windows using a
   DB-level pessimistic write lock.
3. If any window is exhausted, `QuotaExceededException` is thrown; it implements `RetryTimeOverride`.
4. `BJob` detects `RetryTimeOverride` and sets `nextRetryTimestamp` to the quota window end time
   (instead of using exponential backoff).
5. The job is set back to `CREATED` status and resumes at the appropriate time.

When multiple windows are configured, `nextRetryTimestamp` is set to the end of the most
restrictive (latest-resetting) exceeded window.

---

## Integration

### 1. Gradle dependency

```groovy
implementation project(':spvitamin-spring-resilientjobrunner-quota')
```

### 2. Extending the Entity Manager scan

`QuotaCounterEntity` lives in the spvitamin package. For the project's JPA Entity Manager to
recognise it, the scanned packages must be extended in the project's DB configuration.

For Spring Boot projects with an explicit entity manager configuration (a `@Configuration` class
containing `@EnableJpaRepositories` and `LocalContainerEntityManagerFactoryBean`):

```java
// Add a new constant:
import static hu.perit.spvitamin.spring.resilientjobrunner.quota.config.Constants.RESILIENT_JOB_RUNNER_QUOTA_DB_PACKAGE;

// In the @EnableJpaRepositories annotation:
@EnableJpaRepositories(
    basePackages = {YourDbConfig.PACKAGES, RESILIENT_JOB_RUNNER_QUOTA_DB_PACKAGE},
    entityManagerFactoryRef = "...",
    transactionManagerRef = "..."
)

// In the EntityManagerFactory builder call:
builder.dataSource(dataSource)
       .packages(PACKAGES, RESILIENT_JOB_RUNNER_QUOTA_DB_PACKAGE)
       ...
       .build();
```

### 3. Customising the table name and schema (optional)

The default table name defined in the `QuotaCounterEntity` annotation is `quota_counter`; no schema
is specified.

To use a different table name or schema, create a `src/main/resources/META-INF/orm.xml` file in
the project:

```xml
<?xml version="1.0" encoding="UTF-8"?>
<entity-mappings xmlns="https://jakarta.ee/xml/ns/persistence/orm" version="3.1">
    <entity class="hu.perit.spvitamin.spring.resilientjobrunner.quota.db.entity.QuotaCounterEntity">
        <table name="your_table_name" schema="your_schema"/>
    </entity>
</entity-mappings>
```

The orm.xml operates in merge mode: only the table name / schema is overridden; all other
annotations (columns, unique constraint) remain in effect.

> **Note:** If the project already has a `META-INF/orm.xml`, add the `<entity>` element to the
> existing file.

### 4. Liquibase migration

Create a migration file to create the `quota_counter` table:

```yaml
databaseChangeLog:
  - changeSet:
      id: <timestamp>-1
      author: <author>
      objectQuotingStrategy: QUOTE_ONLY_RESERVED_WORDS
      changes:
        - createTable:
            schemaName: <schema>
            tableName: quota_counter
            columns:
              - column:
                  name: id
                  type: BIGINT
                  autoIncrement: true
                  constraints:
                    nullable: false
                    primaryKey: true
                    primaryKeyName: pk_quota_counter
              - column:
                  name: quota_key
                  type: VARCHAR(255)
                  constraints:
                    nullable: false
              - column:
                  name: window_start
                  type: DATETIME
                  constraints:
                    nullable: false
              - column:
                  name: window_duration_seconds
                  type: BIGINT
                  constraints:
                    nullable: false
              - column:
                  name: count
                  type: INT
                  defaultValueNumeric: 0
                  constraints:
                    nullable: false

  - changeSet:
      id: <timestamp>-2
      author: <author>
      objectQuotingStrategy: QUOTE_ONLY_RESERVED_WORDS
      changes:
        - addUniqueConstraint:
            schemaName: <schema>
            tableName: quota_counter
            columnNames: quota_key, window_start, window_duration_seconds
            constraintName: uq_quota_counter_key_window
```

A module with its own database can have its own counter table: extend `QuotaCounterRepo` and `QuotaManagerImpl` the same
way as described for the job table in the README of `spvitamin-spring-resilientjobrunner` (Several job tables), and
pass the transaction manager of that database to the constructor of `QuotaManagerImpl`. `QuotaAwareAbstractProcessor` and
the cleanup scheduler only use the default table.

### 5. Implementing the processor

Extend `QuotaAwareAbstractProcessor` instead of `AbstractProcessor`:

```java
@Slf4j
public class EmailProcessor extends QuotaAwareAbstractProcessor
{
    private static final QuotaConfig QUOTA_CONFIG = QuotaConfig.builder()
            .window(Duration.ofMinutes(1), 20)   // max 20/minute
            .window(Duration.ofHours(1),   80)   // max 80/hour
            .window(Duration.ofDays(1),  5000)   // max 5000/day
            .build();

    public EmailProcessor(ProcessorType processorType, ResilientJobProperties properties)
    {
        super(processorType, properties);
    }

    @Override
    protected String getQuotaKey(ResilientJobEntity entity)
    {
        // Returns the quota key — can be a constant or derived from the entity parameters.
        return "gmail-outbox";
    }

    @Override
    protected QuotaConfig getQuotaConfig()
    {
        return QUOTA_CONFIG;
    }

    @Override
    protected void doProcessJob(ResilientJobEntity entity) throws Exception
    {
        // The actual processing logic — only called when quota allows it.
        // (This replaces the former processJob() body.)
    }

    @Override
    public void onError(ResilientJobEntity entity, Exception e)
    {
        // Error handling — quota exhaustion does NOT arrive here; it is handled by the framework.
    }
}
```

---

## Optional: cleanup scheduler

Expired rows in the `quota_counter` table can optionally be removed by a scheduled task.
Disabled by default.

```yaml
# application.yml
spvitamin:
  quota:
    cleanup:
      enabled: true
      cron: "0 17 3 * * *" # Spring format with 6 fields, daily at 03:17
      retention: PT48H     # delete windows that started more than 48 hours ago
```

The cleanup task is only activated when `@EnableScheduling` is also enabled in the application
(the module manages its own `@EnableScheduling` inside the conditional cleanup configuration).

---

## Architecture

```
QuotaAwareAbstractProcessor
  └── processJob()         [final — do not override]
        ├── QuotaManager.tryConsume(key, config)
        │     ├── ALLOWED  → doProcessJob()  [implement this]
        │     └── DENIED   → QuotaExceededException(retryAfter = window end)
        │                        ↓
        │                   BJob detects RetryTimeOverride
        │                        ↓
        │                   nextRetryTimestamp = window end (not exp. backoff)
        │                        ↓
        │                   job status: CREATED, retried at window end
        └── onError()      [implement this — quota errors do NOT arrive here]
```

### Time window calculation

Fixed windows aligned to UTC epoch multiples:

| Window   | Example: now = 14:37 UTC | Window end |
|----------|--------------------------|------------|
| 1 minute | 14:37:00                 | 14:38:00   |
| 1 hour   | 14:00:00                 | 15:00:00   |
| 1 day    | 00:00:00                 | 00:00:00+1 |

If the daily limit has to be reset at local midnight, use `dailyWindow` instead of `window(Duration.ofDays(1), ...)`:

```java
QuotaConfig.builder()
        .window(Duration.ofMinutes(1), 10)
        .dailyWindow(ZoneId.of("Europe/Budapest"), 500)
        .build();
```

The window lasts from midnight to midnight in the given zone, also on the 23 and 25 hour long days of the daylight
saving changes.

### Multiple windows

When multiple windows are configured and more than one is exceeded, `nextRetryTimestamp` is set
to the **latest** reset time:

```
per-minute: EXCEEDED → retry at: 14:38:00
per-hour:   OK
per-day:    EXCEEDED → retry at: 00:00:00+1

nextRetryTimestamp = max(14:38:00, 00:00:00+1) = 00:00:00+1
```

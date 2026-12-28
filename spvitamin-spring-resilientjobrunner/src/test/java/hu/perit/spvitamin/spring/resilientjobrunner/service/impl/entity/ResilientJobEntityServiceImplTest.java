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

package hu.perit.spvitamin.spring.resilientjobrunner.service.impl.entity;

import hu.perit.spvitamin.spring.resilientjobrunner.ProcessorType;
import hu.perit.spvitamin.spring.resilientjobrunner.ResilientJobStatus;
import hu.perit.spvitamin.spring.resilientjobrunner.config.Constants;
import hu.perit.spvitamin.spring.resilientjobrunner.config.ResilientJobProperties;
import hu.perit.spvitamin.spring.resilientjobrunner.db.entity.ResilientJobEntity;
import hu.perit.spvitamin.spring.resilientjobrunner.db.repo.ResilientJobRepo;
import hu.perit.spvitamin.spring.resilientjobrunner.service.api.ResilientJobEntityService;
import hu.perit.spvitamin.spring.resilientjobrunner.service.impl.SimpleResilientJobParameter;
import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import javax.sql.DataSource;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

@SpringJUnitConfig(ResilientJobEntityServiceImplTest.TestConfig.class)
class ResilientJobEntityServiceImplTest
{
    private static final ProcessorType PROCESSOR_TYPE = ProcessorType.of("test", 1L);

    @Autowired
    private ResilientJobEntityService service;

    @Autowired
    private ResilientJobRepo repo;


    @BeforeEach
    void setUp()
    {
        this.repo.deleteAll();
    }


    @Test
    void createNew_withoutFirstRunAt_shouldBeDueImmediately()
    {
        ResilientJobEntity job = this.service.createNew(properties(), SimpleResilientJobParameter.of(1L));

        assertThat(fetchDueJobs()).extracting(ResilientJobEntity::getId).containsExactly(job.getId());
    }


    @Test
    void createNew_withFutureFirstRunAt_shouldNotBeDueYet()
    {
        OffsetDateTime firstRunAt = OffsetDateTime.now().plusHours(1);

        ResilientJobEntity job = this.service.createNew(properties(), SimpleResilientJobParameter.of(1L), firstRunAt);

        assertThat(fetchDueJobs()).isEmpty();
        assertThat(reload(job).getNextRetryTimestamp()).isCloseTo(firstRunAt, within(1, ChronoUnit.SECONDS));
    }


    @Test
    void createNew_withPastFirstRunAt_shouldBeDue()
    {
        this.service.createNew(properties(), SimpleResilientJobParameter.of(1L), OffsetDateTime.now().minusMinutes(1));

        assertThat(fetchDueJobs()).hasSize(1);
    }


    @Test
    void createNew_sameJobOngoing_shouldKeepOriginalSchedule()
    {
        ResilientJobEntity first = this.service.createNew(properties(), SimpleResilientJobParameter.of(1L));

        ResilientJobEntity second = this.service.createNew(properties(), SimpleResilientJobParameter.of(1L), OffsetDateTime.now().plusHours(1));

        assertThat(second.getId()).isEqualTo(first.getId());
        assertThat(reload(first).getNextRetryTimestamp()).isNull();
    }


    @Test
    void postpone_shouldRescheduleWithoutCountingAFailure()
    {
        ResilientJobEntity job = this.service.createNew(properties(), SimpleResilientJobParameter.of(1L));
        this.service.saveError(job.getId(), ResilientJobStatus.CREATED, null, new IllegalStateException("previous failure"));
        fetchDueJobs();
        OffsetDateTime postponedUntil = OffsetDateTime.now().plusHours(1);

        this.service.postpone(job.getId(), postponedUntil);

        ResilientJobEntity postponed = reload(job);
        assertThat(postponed.getStatus()).isEqualTo(ResilientJobStatus.CREATED);
        assertThat(postponed.getNextRetryTimestamp()).isCloseTo(postponedUntil, within(1, ChronoUnit.SECONDS));
        assertThat(postponed.getRetryCount()).isEqualTo(1L);
        assertThat(postponed.getErrorText()).contains("previous failure");
        assertThat(fetchDueJobs()).isEmpty();
    }


    @Test
    void postponedJobWithoutFailure_shouldRestartRetryTimeoutAtNextRun() throws Exception
    {
        ResilientJobEntity job = this.service.createNew(properties(), SimpleResilientJobParameter.of(1L));
        fetchDueJobs();
        OffsetDateTime firstStarted = reload(job).getProcessingFirstStartedTimestamp();
        this.service.postpone(job.getId(), OffsetDateTime.now().minusSeconds(1));
        Thread.sleep(20);

        fetchDueJobs();

        assertThat(reload(job).getProcessingFirstStartedTimestamp()).isAfter(firstStarted);
    }


    private List<ResilientJobEntity> fetchDueJobs()
    {
        return this.service.getNextBatchAndSetInProgressState(PROCESSOR_TYPE, 0L);
    }


    private ResilientJobEntity reload(ResilientJobEntity job)
    {
        return this.repo.findById(job.getId()).orElseThrow();
    }


    private static ResilientJobProperties properties()
    {
        ResilientJobProperties properties = new ResilientJobProperties();
        properties.setId(PROCESSOR_TYPE.getProcessorId());
        return properties;
    }


    @Configuration
    @EnableTransactionManagement
    @EnableJpaRepositories(basePackages = Constants.RESILIENT_JOB_RUNNER_DB_PACKAGE)
    @Import(ResilientJobEntityServiceImpl.class)
    static class TestConfig
    {
        @Bean
        DataSource dataSource()
        {
            // H2 binds the generated check constraints to the connection that created the table, so it must stay open
            return new SingleConnectionDataSource("jdbc:h2:mem:resilientjob", true);
        }


        @Bean
        LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource dataSource)
        {
            HibernateJpaVendorAdapter vendorAdapter = new HibernateJpaVendorAdapter();
            vendorAdapter.setGenerateDdl(true);
            LocalContainerEntityManagerFactoryBean factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(dataSource);
            factory.setPackagesToScan(Constants.RESILIENT_JOB_RUNNER_DB_PACKAGE);
            factory.setJpaVendorAdapter(vendorAdapter);
            return factory;
        }


        @Bean
        PlatformTransactionManager transactionManager(EntityManagerFactory entityManagerFactory)
        {
            return new JpaTransactionManager(entityManagerFactory);
        }
    }
}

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

package hu.perit.spvitamin.spring.resilientjobrunner.db.repo;

import hu.perit.spvitamin.spring.resilientjobrunner.ResilientJobStatus;
import hu.perit.spvitamin.spring.resilientjobrunner.db.entity.ResilientJobEntity;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import org.springframework.context.annotation.Primary;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * A further job table needs its own sub-interface. This one is the primary, so its injection remains unambiguous.
 */
@Primary
public interface ResilientJobRepo extends JpaRepository<ResilientJobEntity, Long>
{
    // The 'coalesce(e.processingLastStartedTimestamp, e.creationTimestamp)' is only necessary for the database migration
    @Modifying
    @Query("update ResilientJobEntity e set e.status = :targetState, e.retryCount = e.retryCount + 1 where e.processorType = :processorType and e.status = :whereState and coalesce(e.processingLastStartedTimestamp, e.creationTimestamp) < :timestamp")
    int resetStuckInProgressEntities(
            Long processorType,
            OffsetDateTime timestamp,
            ResilientJobStatus whereState,
            ResilientJobStatus targetState
    );


    // We use timeout = -2 which means, skip locked rows. If the underlying database doesn't support SKIP LOCKED,
    // use timeout = 0 which means, do not wait for locked rows.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints({
            @QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"),
            @QueryHint(name = "org.hibernate.lock.timeout", value = "-2")
    })
    @Query("""
            select e from ResilientJobEntity e
            where e.processorType = :processorType
            and e.id > :lastId
            and e.status = :status
            and (e.nextRetryTimestamp is null or e.nextRetryTimestamp <= :now)
            order by e.id""")
    List<ResilientJobEntity> findReadyForProcessing(
            Long processorType,
            long lastId,
            ResilientJobStatus status,
            OffsetDateTime now,
            PageRequest pageRequest
    );


    @Modifying
    @Query("""
            update ResilientJobEntity e set e.status = :status,
            e.processingFirstStartedTimestamp = case
                when (e.retryCount = 0 or e.retryCount is null or e.processingFirstStartedTimestamp is null) then :processingStartedTimestamp
                else e.processingFirstStartedTimestamp
            end,
            e.processingLastStartedTimestamp = :processingStartedTimestamp
            where e.id in :ids""")
    int updateStatusAndProcessingStartedTimestamp(
            List<Long> ids,
            ResilientJobStatus status,
            OffsetDateTime processingStartedTimestamp
    );


    @Modifying
    @Query("update ResilientJobEntity e set e.status = :status, e.nextRetryTimestamp = :nextRetryTimestamp, e.errorText = :errorText, e.retryCount = e.retryCount + 1 where e.id = :id")
    void updateStatusAndError(
            Long id,
            ResilientJobStatus status,
            OffsetDateTime nextRetryTimestamp,
            String errorText
    );

    @Modifying
    @Query("update ResilientJobEntity e set e.status = :status, e.nextRetryTimestamp = :nextRetryTimestamp where e.id = :id")
    void updateStatusAndNextRetryTimestamp(
            Long id,
            ResilientJobStatus status,
            OffsetDateTime nextRetryTimestamp
    );


    @Modifying
    @Query("update ResilientJobEntity e set e.status = :status where e.id in :ids and e.status = :criteria")
    int updateStatusWhere(List<Long> ids, ResilientJobStatus status, ResilientJobStatus criteria);


    Optional<ResilientJobEntity> findByStatusInAndProcessorTypeAndParameterHash(Set<ResilientJobStatus> status, Long processorType, String parameterHash);

    @Modifying
    @Query("update ResilientJobEntity e set e.sagaContext = :contextJson, e.sagaContextVersion = :contextVersion, e.sagaLastStep = :lastStep where e.id = :id")
    void updateSaga(Long id, String contextJson, int contextVersion, String lastStep);
}

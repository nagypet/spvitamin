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

package hu.perit.spvitamin.spring.resilientjobrunner.quota.db.repo;

import hu.perit.spvitamin.spring.resilientjobrunner.quota.db.entity.QuotaCounterEntity;
import jakarta.persistence.LockModeType;
import org.springframework.context.annotation.Primary;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.Optional;

/**
 * A further counter table needs its own sub-interface. This one is the primary, so its injection remains unambiguous.
 */
@Primary
public interface QuotaCounterRepo extends JpaRepository<QuotaCounterEntity, Long>
{
    /**
     * Finds the counter for the given key and window with a pessimistic write lock so that
     * concurrent callers serialise their count updates.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<QuotaCounterEntity> findByQuotaKeyAndWindowStartAndWindowDurationSeconds(
            String quotaKey,
            OffsetDateTime windowStart,
            long windowDurationSeconds
    );

    /**
     * Deletes all counter rows whose window started before {@code cutoff}.
     * Used by the cleanup scheduler to remove expired entries.
     */
    @Modifying
    @Query("DELETE FROM QuotaCounterEntity q WHERE q.windowStart < :cutoff")
    int deleteByWindowStartBefore(@Param("cutoff") OffsetDateTime cutoff);
}

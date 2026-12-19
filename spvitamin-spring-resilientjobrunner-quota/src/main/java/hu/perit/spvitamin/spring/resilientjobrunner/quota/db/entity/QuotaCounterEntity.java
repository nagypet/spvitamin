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

package hu.perit.spvitamin.spring.resilientjobrunner.quota.db.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.Setter;

import java.time.OffsetDateTime;

/**
 * Tracks consumed counts per quota key and fixed time window.
 *
 * <p>The unique constraint on {@code (quota_key, window_start, window_duration_seconds)} ensures
 * at most one counter row per key+window combination. Concurrent inserts are handled via
 * {@code DataIntegrityViolationException} catch + retry in {@code QuotaManagerImpl}.
 */
@Entity
@Table(
    name = "quota_counter",
    uniqueConstraints = @UniqueConstraint(
        name = "uq_quota_counter_key_window",
        columnNames = {"quota_key", "window_start", "window_duration_seconds"}
    )
)
@Getter
@Setter
public class QuotaCounterEntity
{
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "quota_key", nullable = false, length = 255)
    private String quotaKey;

    @Column(name = "window_start", nullable = false)
    private OffsetDateTime windowStart;

    /** Duration of the window in seconds (e.g. 3600 for hourly, 86400 for daily). */
    @Column(name = "window_duration_seconds", nullable = false)
    private long windowDurationSeconds;

    @Column(nullable = false)
    private int count;
}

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

package hu.perit.spvitamin.spring.resilientjobrunner.quota.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Configuration for the optional quota-counter cleanup scheduler.
 *
 * <pre>{@code
 * spvitamin:
 *   quota:
 *     cleanup:
 *       enabled: true
 *       cron: "0 0 3 * * *" # daily at 03:00
 *       retention: PT48H    # keep counters for 48 hours after window start
 * }</pre>
 */
@Data
@ConfigurationProperties(prefix = "spvitamin.quota.cleanup")
public class QuotaCleanupProperties
{
    /** Set to {@code true} to activate the scheduled cleanup task. Default: {@code false}. */
    private boolean enabled = false;

    /**
     * Cron expression (6-field Spring format, local timezone) for the cleanup schedule.
     * Default: daily at 03:17 (off-round to avoid fleet thundering-herd).
     */
    private String cron = "0 17 3 * * *";

    /**
     * How long to retain expired counter rows after their window start.
     * Rows whose {@code window_start} is older than {@code now - retention} are deleted.
     * Default: 48 hours.
     */
    private Duration retention = Duration.ofHours(48);
}

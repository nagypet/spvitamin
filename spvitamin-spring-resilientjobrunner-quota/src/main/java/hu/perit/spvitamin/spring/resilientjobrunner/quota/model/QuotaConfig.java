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

package hu.perit.spvitamin.spring.resilientjobrunner.quota.model;

import java.time.Duration;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Holds one or more {@link QuotaWindow} definitions for a quota-aware processor.
 *
 * <p>Usage:
 * <pre>{@code
 * QuotaConfig.builder()
 *     .window(Duration.ofMinutes(1), 10)   // max 10 per minute
 *     .window(Duration.ofHours(1),  100)   // max 100 per hour
 *     .window(Duration.ofDays(1),   500)   // max 500 per day
 *     .build();
 * }</pre>
 */
public class QuotaConfig
{
    private final List<QuotaWindow> windows;

    private QuotaConfig(List<QuotaWindow> windows)
    {
        if (windows.isEmpty())
        {
            throw new IllegalArgumentException("QuotaConfig must contain at least one window");
        }
        this.windows = Collections.unmodifiableList(windows);
    }

    public List<QuotaWindow> getWindows()
    {
        return windows;
    }

    public static Builder builder()
    {
        return new Builder();
    }

    public static class Builder
    {
        private final List<QuotaWindow> windows = new ArrayList<>();

        public Builder window(Duration duration, int limit)
        {
            if (duration.isZero() || duration.isNegative())
            {
                throw new IllegalArgumentException("Window duration must be positive");
            }
            return addWindow(new QuotaWindow(duration, limit));
        }

        /**
         * A calendar day from midnight to midnight in the given time zone, also on the days of daylight saving changes.
         */
        public Builder dailyWindow(ZoneId zoneId, int limit)
        {
            Objects.requireNonNull(zoneId, "zoneId must not be null");
            return addWindow(new QuotaWindow(Duration.ofDays(1), limit, zoneId));
        }

        private Builder addWindow(QuotaWindow window)
        {
            if (window.getLimit() <= 0)
            {
                throw new IllegalArgumentException("Window limit must be positive");
            }
            this.windows.add(window);
            return this;
        }

        public QuotaConfig build()
        {
            return new QuotaConfig(windows);
        }
    }
}

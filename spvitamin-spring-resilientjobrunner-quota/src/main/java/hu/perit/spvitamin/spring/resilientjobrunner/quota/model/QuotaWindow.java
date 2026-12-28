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

import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.time.Duration;
import java.time.ZoneId;

/**
 * A single quota window: at most {@code limit} operations per {@code duration}.
 *
 * <p>Without a {@code zoneId} the window is aligned to UTC epoch multiples. With a {@code zoneId} the window is a
 * calendar day in that zone.
 */
@Getter
@RequiredArgsConstructor
public class QuotaWindow
{
    private final Duration duration;
    private final int limit;
    private final ZoneId zoneId;


    public QuotaWindow(Duration duration, int limit)
    {
        this(duration, limit, null);
    }


    public boolean isCalendarDay()
    {
        return this.zoneId != null;
    }
}

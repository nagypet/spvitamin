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

package hu.perit.spvitamin.spring.resilientjobrunner.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ResilientJobPropertiesTest
{
    @Test
    void retryDelays_shouldBeBoundFromCommaSeparatedValue()
    {
        ResilientJobProperties properties = bind(Map.of("job.id", "1", "job.retry-delays", "1m, 5m, 15m, 60m"));

        assertThat(properties.hasFixedRetryDelays()).isTrue();
        assertThat(properties.getRetryDelays())
                .containsExactly(Duration.ofMinutes(1), Duration.ofMinutes(5), Duration.ofMinutes(15), Duration.ofMinutes(60));
    }


    @Test
    void retryDelays_shouldBeEmptyByDefault()
    {
        assertThat(bind(Map.of("job.id", "1")).hasFixedRetryDelays()).isFalse();
    }


    private static ResilientJobProperties bind(Map<String, String> source)
    {
        return new Binder(new MapConfigurationPropertySource(source)).bind("job", ResilientJobProperties.class).get();
    }
}

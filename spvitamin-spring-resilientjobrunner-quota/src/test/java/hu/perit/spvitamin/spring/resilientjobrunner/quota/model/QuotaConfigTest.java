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

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class QuotaConfigTest
{
    // -------------------------------------------------------------------------
    // Builder validation
    // -------------------------------------------------------------------------


    @Test
    void build_noWindows_throwsIllegalArgumentException()
    {
        assertThatThrownBy(() -> QuotaConfig.builder().build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("at least one window");
    }


    @Test
    void window_zeroDuration_throwsIllegalArgumentException()
    {
        assertThatThrownBy(() -> QuotaConfig.builder().window(Duration.ZERO, 10))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("positive");
    }


    @Test
    void window_negativeDuration_throwsIllegalArgumentException()
    {
        assertThatThrownBy(() -> QuotaConfig.builder().window(Duration.ofSeconds(-1), 10))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("positive");
    }


    @Test
    void window_zeroLimit_throwsIllegalArgumentException()
    {
        assertThatThrownBy(() -> QuotaConfig.builder().window(Duration.ofMinutes(1), 0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("positive");
    }


    @Test
    void window_negativeLimit_throwsIllegalArgumentException()
    {
        assertThatThrownBy(() -> QuotaConfig.builder().window(Duration.ofMinutes(1), -1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("positive");
    }


    // -------------------------------------------------------------------------
    // Successful build
    // -------------------------------------------------------------------------


    @Test
    void build_singleWindow_storesWindowCorrectly()
    {
        QuotaConfig config = QuotaConfig.builder()
                .window(Duration.ofMinutes(1), 20)
                .build();

        assertThat(config.getWindows()).hasSize(1);
        assertThat(config.getWindows().get(0).getDuration()).isEqualTo(Duration.ofMinutes(1));
        assertThat(config.getWindows().get(0).getLimit()).isEqualTo(20);
    }


    @Test
    void build_multipleWindows_storesAllInOrder()
    {
        QuotaConfig config = QuotaConfig.builder()
                .window(Duration.ofMinutes(1), 20)
                .window(Duration.ofHours(1), 80)
                .window(Duration.ofDays(1), 5000)
                .build();

        assertThat(config.getWindows()).hasSize(3);
        assertThat(config.getWindows().get(0).getDuration()).isEqualTo(Duration.ofMinutes(1));
        assertThat(config.getWindows().get(1).getDuration()).isEqualTo(Duration.ofHours(1));
        assertThat(config.getWindows().get(2).getDuration()).isEqualTo(Duration.ofDays(1));
        assertThat(config.getWindows().get(0).getLimit()).isEqualTo(20);
        assertThat(config.getWindows().get(1).getLimit()).isEqualTo(80);
        assertThat(config.getWindows().get(2).getLimit()).isEqualTo(5000);
    }


    @Test
    void getWindows_returnsImmutableList()
    {
        QuotaConfig config = QuotaConfig.builder()
                .window(Duration.ofMinutes(1), 10)
                .build();

        assertThatThrownBy(() -> config.getWindows().add(new QuotaWindow(Duration.ofHours(1), 100)))
                .isInstanceOf(UnsupportedOperationException.class);
    }
}

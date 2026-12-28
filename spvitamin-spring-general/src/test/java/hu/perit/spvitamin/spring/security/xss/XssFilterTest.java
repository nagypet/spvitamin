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

package hu.perit.spvitamin.spring.security.xss;

import jakarta.servlet.Filter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class XssFilterTest
{
    private static final String EXCLUDED_PATH = "/api/webhook";
    private static final String BODY = "{ \"id\" : \"<script>alert(1)</script>42\" }";
    private static final String SANITIZED_BODY = "{\"id\":\"42\"}";

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner().withUserConfiguration(XssFilterConfig.class);


    @Test
    void excludedPath_shouldReceiveTheOriginalBody() throws Exception
    {
        assertThat(filter(withExclusion(), "", EXCLUDED_PATH)).isEqualTo(BODY);
        assertThat(filter(withExclusion(), "/app", "/app" + EXCLUDED_PATH)).isEqualTo(BODY);
    }


    @ParameterizedTest
    @ValueSource(strings = {"/api/other", "/api", EXCLUDED_PATH + "/", EXCLUDED_PATH + "/other", "/other" + EXCLUDED_PATH, EXCLUDED_PATH + ";a=b", "/api/%77ebhook"})
    void otherPath_shouldBeSanitized(String path) throws Exception
    {
        assertThat(filter(withExclusion(), "", path)).isEqualTo(SANITIZED_BODY);
    }


    @Test
    void withoutExclusion_everyPathShouldBeSanitized() throws Exception
    {
        assertThat(filter(this.contextRunner, "", EXCLUDED_PATH)).isEqualTo(SANITIZED_BODY);
    }


    private ApplicationContextRunner withExclusion()
    {
        return this.contextRunner.withBean(XssFilterExclusion.class, () -> new XssFilterExclusion(EXCLUDED_PATH));
    }


    /**
     * @return the body received by the endpoint
     */
    private static String filter(ApplicationContextRunner contextRunner, String contextPath, String uri) throws Exception
    {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", uri);
        request.setContextPath(contextPath);
        request.setContentType("application/json");
        request.setContent(BODY.getBytes(StandardCharsets.UTF_8));
        MockFilterChain chain = new MockFilterChain();

        contextRunner.run(context -> {
            Filter filter = context.getBean(FilterRegistrationBean.class).getFilter();
            filter.doFilter(request, new MockHttpServletResponse(), chain);
        });

        return new String(chain.getRequest().getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    }
}

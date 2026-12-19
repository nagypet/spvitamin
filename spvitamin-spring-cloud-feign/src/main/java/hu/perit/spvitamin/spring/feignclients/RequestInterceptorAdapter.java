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

package hu.perit.spvitamin.spring.feignclients;

import feign.RequestInterceptor;
import feign.RequestTemplate;

import java.util.ArrayList;
import java.util.List;

public class RequestInterceptorAdapter implements RequestInterceptor
{
    private final List<RequestInterceptor> interceptors = new ArrayList<>();

    public void addInterceptor(RequestInterceptor interceptor)
    {
       this.interceptors.add(interceptor);
    }

    @Override
    public void apply(RequestTemplate requestTemplate)
    {
        this.interceptors.forEach(interceptor -> interceptor.apply(requestTemplate));

        // Default Content-Type fallback: if no interceptor set it, use application/json for body-bearing methods
        boolean hasContentType = requestTemplate.headers().keySet().stream()
                .anyMatch(h -> h.equalsIgnoreCase("Content-Type"));
        if (!hasContentType)
        {
            String method = requestTemplate.method();
            if ("POST".equalsIgnoreCase(method) || "PUT".equalsIgnoreCase(method) || "PATCH".equalsIgnoreCase(method))
            {
                requestTemplate.header("Content-Type", "application/json");
            }
        }
    }
}

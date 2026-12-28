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

/**
 * The XssFilter leaves the requests of this path untouched. Needed for endpoints verifying a signature of the raw body,
 * because the sanitization rewrites the JSON. Such an endpoint has to treat the content as untrusted.
 *
 * <p>Declare it as a bean. The path is within the application, and only an exact match is excluded.</p>
 */
public record XssFilterExclusion(String path)
{
}

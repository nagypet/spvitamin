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

package hu.perit.spvitamin.spring.security.soap;

import org.springframework.security.core.AuthenticationException;

/**
 * Strategy for producing a SOAP method's return value when authentication fails.
 * <p>
 * SOAP endpoints return protocol-level error codes embedded in the domain response
 * rather than HTTP status codes, so a plain exception cannot be used to signal
 * authentication failure through the method's declared return type.
 * <p>
 * Register exactly one implementation as a Spring bean. The
 * {@link SoapAuthenticationAspect} will call {@link #resolve} when
 * {@code AuthenticationManager.authenticate()} throws an
 * {@link AuthenticationException}. If no bean is present, the exception is
 * re-thrown as-is.
 *
 * <pre>{@code
 * @Component
 * public class MyResolver implements SoapAuthFailureResolver {
 *     public Object resolve(Class<?> returnType, AuthenticationException ex) {
 *         if (Integer.class == returnType) return ErrorCode.UNAUTHORIZED;
 *         if (String.class  == returnType) return "ERROR:401";
 *         return null; // null → re-throw
 *     }
 * }
 * }</pre>
 *
 * @see SoapAuthenticationAspect
 */
@FunctionalInterface
public interface SoapAuthFailureResolver
{
    /**
     * Produces a return value compatible with the failing method's declared return type.
     *
     * @param returnType the declared return type of the annotated SOAP method
     * @param ex         the authentication exception that was thrown
     * @return the value to return from the method, or {@code null} to re-throw {@code ex}
     */
    Object resolve(Class<?> returnType, AuthenticationException ex);
}

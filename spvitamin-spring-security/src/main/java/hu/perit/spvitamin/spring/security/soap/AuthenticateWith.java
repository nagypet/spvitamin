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

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a SOAP endpoint method for Spring Security-based authentication.
 * <p>
 * The annotated method must have two String parameters whose names match
 * {@link #usernameParam()} and {@link #passwordParam()}. The
 * {@link SoapAuthenticationAspect} will extract these values, authenticate
 * via Spring's {@code AuthenticationManager}, and populate the
 * {@code SecurityContextHolder} before the method body executes.
 * <p>
 * The security context is always cleared after the method returns (stateless).
 *
 * <pre>{@code
 * @AuthenticateWith(usernameParam = "email", passwordParam = "password")
 * public Integer uploadInvoice(String psHuId, String email, String password, ...) { ... }
 * }</pre>
 *
 * @see SoapAuthenticationAspect
 * @see EnableSoapAuthentication
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface AuthenticateWith
{
    /** Name of the method parameter that holds the username. */
    String usernameParam();

    /** Name of the method parameter that holds the password. */
    String passwordParam();
}

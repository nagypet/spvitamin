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

import org.springframework.context.annotation.Import;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Enables the {@link SoapAuthenticationAspect} for SOAP endpoint authentication.
 * <p>
 * Place this annotation on any {@code @Configuration} class together with the
 * application's Spring Security configuration. The aspect will intercept all
 * methods annotated with {@link AuthenticateWith} and authenticate them via
 * the configured {@code AuthenticationManager}.
 * <p>
 * Optionally register a {@link SoapAuthFailureResolver} bean to map
 * authentication failures to SOAP error return values instead of letting
 * the exception propagate.
 *
 * <pre>{@code
 * @Configuration
 * @EnableSoapAuthentication
 * @EnableLocalUserAuthProvider
 * public class WebSecurityConfig { ... }
 * }</pre>
 *
 * @see AuthenticateWith
 * @see SoapAuthFailureResolver
 * @see SoapAuthenticationAspect
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Import(SoapAuthenticationConfig.class)
public @interface EnableSoapAuthentication
{
}

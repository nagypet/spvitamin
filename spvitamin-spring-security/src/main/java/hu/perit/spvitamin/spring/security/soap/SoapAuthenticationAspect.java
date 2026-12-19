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

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Pointcut;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.lang.Nullable;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;

import java.lang.reflect.Method;

/**
 * AOP aspect that performs Spring Security authentication for SOAP endpoint methods
 * annotated with {@link AuthenticateWith}.
 * <p>
 * For each intercepted call the aspect:
 * <ol>
 *   <li>Extracts the username and password from the named method parameters.</li>
 *   <li>Calls {@link AuthenticationManager#authenticate} with a
 *       {@link UsernamePasswordAuthenticationToken}.</li>
 *   <li>On success: sets the result in {@link SecurityContextHolder} and proceeds.</li>
 *   <li>On failure: delegates to {@link SoapAuthFailureResolver} if one is registered,
 *       otherwise re-throws the {@link AuthenticationException}.</li>
 *   <li>Always clears the security context in a {@code finally} block (stateless).</li>
 * </ol>
 *
 * @see AuthenticateWith
 * @see SoapAuthFailureResolver
 * @see EnableSoapAuthentication
 */
@Aspect
@Slf4j
@RequiredArgsConstructor
public class SoapAuthenticationAspect
{
    private final AuthenticationManager authenticationManager;

    @Nullable
    private final SoapAuthFailureResolver failureResolver;


    @Pointcut("@annotation(hu.perit.spvitamin.spring.security.soap.AuthenticateWith)")
    public void authenticateWithPointcut()
    {
    }


    @Around("authenticateWithPointcut()")
    public Object authenticate(ProceedingJoinPoint pjp) throws Throwable
    {
        MethodSignature signature = (MethodSignature) pjp.getSignature();
        Method method = signature.getMethod();
        AuthenticateWith annotation = method.getAnnotation(AuthenticateWith.class);

        String[] paramNames = signature.getParameterNames();
        Object[] args = pjp.getArgs();

        String username = getStringParam(method, paramNames, args, annotation.usernameParam());
        String password = getStringParam(method, paramNames, args, annotation.passwordParam());

        try
        {
            Authentication auth = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(username, password));
            SecurityContextHolder.getContext().setAuthentication(auth);
            log.debug("SOAP authentication succeeded for user '{}'", username);
        }
        catch (AuthenticationException ex)
        {
            log.debug("SOAP authentication failed for user '{}': {}", username, ex.getMessage());
            if (this.failureResolver != null)
            {
                Object failureResult = this.failureResolver.resolve(method.getReturnType(), ex);
                if (failureResult != null)
                {
                    return failureResult;
                }
            }
            throw ex;
        }

        try
        {
            return pjp.proceed();
        }
        finally
        {
            SecurityContextHolder.clearContext();
        }
    }


    private static String getStringParam(Method method, String[] paramNames, Object[] args, String targetName)
    {
        for (int i = 0; i < paramNames.length; i++)
        {
            if (targetName.equals(paramNames[i]))
            {
                Object value = args[i];
                if (value instanceof String s)
                {
                    return s;
                }
                throw new IllegalArgumentException(String.format(
                        "@AuthenticateWith on %s.%s: parameter '%s' is not a String (found: %s)",
                        method.getDeclaringClass().getSimpleName(), method.getName(),
                        targetName, value == null ? "null" : value.getClass().getName()));
            }
        }
        throw new IllegalArgumentException(String.format(
                "@AuthenticateWith on %s.%s: no parameter named '%s' found",
                method.getDeclaringClass().getSimpleName(), method.getName(), targetName));
    }
}

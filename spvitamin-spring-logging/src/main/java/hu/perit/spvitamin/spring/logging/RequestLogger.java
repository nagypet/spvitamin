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

package hu.perit.spvitamin.spring.logging;

import hu.perit.spvitamin.core.StackTracer;
import hu.perit.spvitamin.core.thing.PrinterVisitor;
import hu.perit.spvitamin.core.thing.Thing;
import hu.perit.spvitamin.spring.httplogging.LoggingHelper;
import hu.perit.spvitamin.spring.restmethodlogger.Arguments;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * This logger can handle a REST or SOAP request object. Sensitive fields will not be logged, and byte[] will be logged
 * only with its size. The credentials in HttpHeaders are masked.
 */

@NoArgsConstructor(access = AccessLevel.PRIVATE)
@Slf4j
public final class RequestLogger
{
    public static final String PASSWORD = "password";

    public static String toSubject(Object request)
    {
        try
        {
            Thing thing = Thing.from(toLoggable(request));
            RequestLoggerVisitor visitor = new RequestLoggerVisitor(PrinterVisitor.Options.builder().hidePasswords(true).ignoreNulls(true).build());
            thing.accept(visitor);
            return visitor.getJson();
        }
        catch (Exception e)
        {
            log.error(StackTracer.toString(e));
            return e.toString();
        }
    }


    public static String toSubject(Arguments arguments)
    {
        if (arguments.isEmpty())
        {
            return "";
        }

        try
        {
            Thing thing = Thing.from(toLoggable(arguments));
            RequestLoggerVisitor visitor = new RequestLoggerVisitor(PrinterVisitor.Options.builder().hidePasswords(true).ignoreNulls(true).build());
            thing.accept(visitor);
            return visitor.getJson();
        }
        catch (Exception e)
        {
            log.error(StackTracer.toString(e));
            return e.toString();
        }
    }


    private static Map<String, Object> toLoggable(Arguments arguments)
    {
        Map<String, Object> loggableArguments = new LinkedHashMap<>();
        arguments.getArgumentMap().forEach((name, value) -> loggableArguments.put(name, toLoggable(value)));
        return loggableArguments;
    }


    /**
     * HttpHeaders is not a Map, its getters would show only the well-known headers.
     */
    private static Object toLoggable(Object value)
    {
        return value instanceof HttpHeaders headers ? LoggingHelper.getMaskedHeaders(headers) : value;
    }
}

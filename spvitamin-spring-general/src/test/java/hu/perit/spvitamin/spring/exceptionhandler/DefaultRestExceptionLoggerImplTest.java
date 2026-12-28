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

package hu.perit.spvitamin.spring.exceptionhandler;

import hu.perit.spvitamin.core.exception.LogLevel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(OutputCaptureExtension.class)
class DefaultRestExceptionLoggerImplTest
{
    private static final String SSE_PATH = "uri=/frontend/sse/mail-operations/subscribe";

    private final DefaultRestExceptionLoggerImpl exceptionLogger = new DefaultRestExceptionLoggerImpl();


    @Test
    void disconnectedClient_shouldNotBeLogged(CapturedOutput output)
    {
        IOException cause = new IOException("An established connection was aborted by the software in your host machine");

        this.exceptionLogger.log(SSE_PATH, new AsyncRequestNotUsableException("Disconnected client", cause), LogLevel.ERROR);

        // The output may contain the log of the other test, too
        assertThat(output).doesNotContain(AsyncRequestNotUsableException.class.getSimpleName());
    }


    @Test
    void anyOtherException_shouldBeLogged(CapturedOutput output)
    {
        this.exceptionLogger.log(SSE_PATH, new IOException("Test"), LogLevel.ERROR);

        assertThat(output).contains(SSE_PATH, "Test");
    }
}

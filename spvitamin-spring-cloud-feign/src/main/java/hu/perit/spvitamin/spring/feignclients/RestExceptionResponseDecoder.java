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

import feign.FeignException;
import feign.RetryableException;
import feign.Response;
import feign.codec.ErrorDecoder;
import hu.perit.spvitamin.json.JSonSerializer;
import hu.perit.spvitamin.spring.exceptionhandler.RestExceptionResponse;
import org.springframework.http.HttpStatusCode;
import tools.jackson.core.JacksonException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * @author Peter Nagy
 */

public class RestExceptionResponseDecoder implements ErrorDecoder
{
    private final ErrorDecoder defaultErrorDecoder = new Default();

    @Override
    public Exception decode(String methodKey, Response response)
    {
        HttpStatusCode httpStatus = HttpStatusCode.valueOf(response.status());
        if (httpStatus.isError() && response.body() != null)
        {
            byte[] responseBody;
            try (InputStream inputStream = response.body().asInputStream())
            {
                responseBody = inputStream.readAllBytes();
            }
            catch (IOException ex)
            {
                return this.defaultErrorDecoder.decode(methodKey, response);
            }

            Response responseWithBody = response.toBuilder().body(responseBody).build();
            Exception reconstructedException = null;
            try
            {
                String body = new String(responseBody, StandardCharsets.UTF_8);
                RestExceptionResponse exceptionResponse = JSonSerializer.fromJson(body, RestExceptionResponse.class);
                reconstructedException = this.getException(exceptionResponse);
            }
            catch (JacksonException ex)
            {
                // Error response could not be converted into a RestExceptionResponse
            }

            Exception feignException = this.defaultErrorDecoder.decode(methodKey, responseWithBody);
            if (reconstructedException != null && feignException instanceof FeignException decodedFeignException)
            {
                this.addCause(decodedFeignException, reconstructedException);
            }
            return feignException;
        }

        return this.defaultErrorDecoder.decode(methodKey, response);
    }


    private Exception getException(RestExceptionResponse exceptionResponse)
    {
        if (exceptionResponse != null && exceptionResponse.getException() != null)
        {
            return exceptionResponse.getException().toException(exceptionResponse.getTraceId());
        }
        return null;
    }


    private void addCause(FeignException feignException, Exception cause)
    {
        if (feignException instanceof RetryableException retryableException)
        {
            Throwable retryableCause = retryableException.getCause();
            if (retryableCause instanceof FeignException causeFeignException)
            {
                causeFeignException.initCause(cause);
                return;
            }
        }
        feignException.initCause(cause);
    }

}

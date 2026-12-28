package hu.perit.spvitamin.spring.feignclients;

import feign.Client;
import feign.Feign;
import feign.FeignException;
import feign.Request;
import feign.RequestLine;
import feign.Response;
import feign.RetryableException;
import feign.Retryer;
import hu.perit.spvitamin.core.StackTracer;
import hu.perit.spvitamin.core.exception.ServerException;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

@Slf4j
class RestExceptionResponseDecoderTest
{
    private final RestExceptionResponseDecoder decoder = new RestExceptionResponseDecoder();


    @Test
    void decode_shouldKeepReconstructedExceptionAsCause_andHttpStatus()
    {
        Response response = response(499, restExceptionBody("java.lang.IllegalArgumentException", "trace-123"));

        Exception exception = decoder.decode("testMethod", response);
        log.info("exception: {}", StackTracer.toString(exception));

        assertThat(exception).isInstanceOf(FeignException.class);
        FeignException feignException = (FeignException) exception;
        assertThat(feignException.status()).isEqualTo(499);
        assertThat(feignException.getCause()).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("remote failure");
    }


    @Test
    void decode_shouldPreserveFeignStatusSubtype_whenReconstructionSucceeds()
    {
        Response response = response(400, restExceptionBody("java.lang.IllegalArgumentException", "trace-400"));

        Exception exception = decoder.decode("testMethod", response);
        log.info("exception: {}", StackTracer.toString(exception));

        assertThat(exception).isInstanceOf(FeignException.BadRequest.class);
        assertThat(((FeignException) exception).status()).isEqualTo(400);
        assertThat(exception.getCause()).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("remote failure");
    }


    @Test
    void decode_shouldKeepServerExceptionFallbackAsCause_whenExceptionClassIsUnknown()
    {
        Response response = response(500, restExceptionBody("example.UnknownRemoteException", "trace-456"));

        Exception exception = decoder.decode("testMethod", response);
        log.info("exception: {}", StackTracer.toString(exception));

        assertThat(exception).isInstanceOf(FeignException.class);
        assertThat(exception.getCause()).isInstanceOf(ServerException.class);
        assertThat(((ServerException) exception.getCause()).getTraceId()).isEqualTo("trace-456");
    }


    @Test
    void decode_shouldPreserveBodyForDefaultErrorDecoder_whenBodyCannotBeParsed()
    {
        String body = "not-json";

        Exception exception = decoder.decode("testMethod", response(500, body));
        log.info("exception: {}", StackTracer.toString(exception));

        assertThat(exception).isInstanceOf(FeignException.class);
        assertThat(((FeignException) exception).contentUTF8()).isEqualTo(body);
    }


    @Test
    void decode_shouldUseDefaultErrorDecoder_whenBodyIsEmpty()
    {
        Response response = Response.builder()
                .status(500)
                .reason("Remote error")
                .request(request())
                .headers(Map.of())
                .body(new byte[0])
                .build();

        Exception exception = decoder.decode("testMethod", response);
        log.info("exception: {}", StackTracer.toString(exception));

        assertThat(exception).isInstanceOf(FeignException.class);
        assertThat(((FeignException) exception).status()).isEqualTo(500);
    }


    @Test
    void decode_shouldKeepRetryableExceptionAndReconstructedCause()
    {
        Response response = response(503, restExceptionBody("java.lang.IllegalStateException", "trace-789"),
                Map.of("Retry-After", List.of("0")));

        Exception exception = decoder.decode("testMethod", response);
        log.info("exception: {}", StackTracer.toString(exception));

        assertThat(exception).isInstanceOf(RetryableException.class);
        assertThat(((RetryableException) exception).status()).isEqualTo(503);
        assertThat(((RetryableException) exception).retryAfter()).isNotNull();
        assertThat(exception.getCause()).isInstanceOf(FeignException.ServiceUnavailable.class);
        assertThat(exception.getCause().getCause()).isInstanceOf(IllegalStateException.class)
                .hasMessage("remote failure");
    }


    @Test
    void feignClient_shouldRetry_whenDecodedErrorIsRetryable()
    {
        AtomicInteger requestCount = new AtomicInteger();
        Client client = (request, options) ->
        {
            if (requestCount.incrementAndGet() == 1)
            {
                return response(503, restExceptionBody("java.lang.IllegalStateException", "trace-retry"), request,
                        Map.of("Retry-After", List.of("0")));
            }
            return response(200, "", request, Map.of());
        };

        TestClient feignClient = Feign.builder()
                .client(client)
                .errorDecoder(decoder)
                .retryer(new RetryOnce())
                .target(TestClient.class, "http://localhost");

        feignClient.call();

        assertThat(requestCount).hasValue(2);
    }


    private static Response response(int status, String body)
    {
        return response(status, body, request(), Map.of());
    }


    private static Response response(int status, String body, Map<String, Collection<String>> headers)
    {
        return response(status, body, request(), headers);
    }


    private static Response response(int status, String body, Request request, Map<String, Collection<String>> headers)
    {
        return Response.builder()
                .status(status)
                .reason("Remote error")
                .request(request)
                .headers(headers)
                .body(body, StandardCharsets.UTF_8)
                .build();
    }


    private static Request request()
    {
        return Request.create(Request.HttpMethod.GET, "/test", Map.of(), null, null, null);
    }


    private static String restExceptionBody(String exceptionClass, String traceId)
    {
        return "{\"status\":400,\"traceId\":\"" + traceId + "\",\"exception\":{" +
                "\"exceptionClass\":\"" + exceptionClass + "\",\"superClasses\":[\"java.lang.RuntimeException\"]," +
                "\"message\":\"remote failure\"}}";
    }


    private interface TestClient
    {
        @RequestLine("GET /test")
        void call();
    }


    private static class RetryOnce implements Retryer
    {
        private boolean retried;

        @Override
        public void continueOrPropagate(RetryableException exception)
        {
            if (this.retried)
            {
                throw exception;
            }
            this.retried = true;
        }

        @Override
        public Retryer clone()
        {
            return new RetryOnce();
        }
    }
}

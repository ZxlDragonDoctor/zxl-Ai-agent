package com.zxl.zxlaiagent.multiagent.config;

import org.junit.jupiter.api.Test;
import org.springframework.http.*;
import org.springframework.http.client.*;
import org.springframework.web.client.*;
import java.io.*;
import java.net.*;
import java.net.http.HttpTimeoutException;
import java.util.*;
import java.util.concurrent.CancellationException;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TimeoutNormalizingClientHttpRequestFactoryTest {
    private static CancellationException timerCancellation() {
        var error = new CancellationException("Request cancelled");
        error.setStackTrace(new StackTraceElement[]{new StackTraceElement(
            "org.springframework.http.client.JdkClientHttpRequest$TimeoutHandler", "lambda$new$0", "JdkClientHttpRequest.java", 234)});
        return error;
    }
    @Test void spring627TimerCancellationIsTimeoutWithoutCancellationCause() throws Exception {
        var delegate = mock(ClientHttpRequest.class);
        var cancellation = timerCancellation();
        doAnswer(invocation -> { throw cancellation; }).when(delegate).execute();
        var request = TimeoutNormalizingClientHttpRequestFactory.wrap(delegate);
        var timeout = assertThrows(HttpTimeoutException.class, request::execute);
        assertNull(timeout.getCause());
        assertArrayEquals(new Throwable[]{cancellation}, timeout.getSuppressed());
    }
    @Test void genuineCancellationKeepsExactInstance() throws Exception {
        var delegate = mock(ClientHttpRequest.class);
        var cancellation = new CancellationException("Caller cancelled");
        doAnswer(invocation -> { throw cancellation; }).when(delegate).execute();
        assertSame(cancellation, assertThrows(CancellationException.class,
            () -> TimeoutNormalizingClientHttpRequestFactory.wrap(delegate).execute()));
    }
    @Test void unrelatedTimerClassDoesNotBecomeTimeout() throws Exception {
        var delegate = mock(ClientHttpRequest.class);
        var cancellation = timerCancellation();
        cancellation.setStackTrace(new StackTraceElement[]{new StackTraceElement(
            "example.TimeoutHandler", "lambda$new$0", "Other.java", 1)});
        doAnswer(invocation -> { throw cancellation; }).when(delegate).execute();
        assertSame(cancellation, assertThrows(CancellationException.class,
            () -> TimeoutNormalizingClientHttpRequestFactory.wrap(delegate).execute()));
    }
    @Test void streamingRequestMetadataBodyAndResponseRemainTransparent() throws Exception {
        var delegate = mock(ClientHttpRequest.class, withSettings().extraInterfaces(StreamingHttpOutputMessage.class));
        var response = mock(ClientHttpResponse.class);
        var uri = URI.create("http://127.0.0.1/stream");
        var headers = new HttpHeaders(); var attributes = new HashMap<String,Object>();
        var output = new ByteArrayOutputStream();
        when(delegate.getURI()).thenReturn(uri); when(delegate.getMethod()).thenReturn(HttpMethod.POST);
        when(delegate.getHeaders()).thenReturn(headers); when(delegate.getAttributes()).thenReturn(attributes);
        when(delegate.getBody()).thenReturn(output); when(delegate.execute()).thenReturn(response);
        var wrapped = TimeoutNormalizingClientHttpRequestFactory.wrap(delegate);
        assertSame(uri,wrapped.getURI()); assertSame(HttpMethod.POST,wrapped.getMethod());
        assertSame(headers,wrapped.getHeaders()); assertSame(attributes,wrapped.getAttributes());
        assertSame(output,wrapped.getBody());
        StreamingHttpOutputMessage.Body body = stream -> stream.write(42);
        assertInstanceOf(StreamingHttpOutputMessage.class,wrapped).setBody(body);
        verify((StreamingHttpOutputMessage)delegate).setBody(body);
        try(var actual=wrapped.execute()){ assertSame(response,actual); }
        verify(response).close();
    }
    @Test void restClientPublishesResourceAccessTimeoutAndNotCallerCancellation() throws Exception {
        var delegate = mock(ClientHttpRequest.class);
        when(delegate.getURI()).thenReturn(URI.create("http://127.0.0.1/fixture"));
        when(delegate.getMethod()).thenReturn(HttpMethod.GET);
        when(delegate.getHeaders()).thenReturn(new HttpHeaders());
        when(delegate.getAttributes()).thenReturn(new HashMap<>());
        var cancellation = timerCancellation();
        doAnswer(invocation -> { throw cancellation; }).when(delegate).execute();
        var factory = new TimeoutNormalizingClientHttpRequestFactory((uri, method) -> delegate);
        var client = RestClient.builder().requestFactory(factory).build();
        var error = assertThrows(ResourceAccessException.class,
            () -> client.get().uri("http://127.0.0.1/fixture").retrieve().body(String.class));
        assertInstanceOf(HttpTimeoutException.class,error.getCause());
        assertNull(error.getCause().getCause());
        assertEquals("EXECUTION_ERROR", com.zxl.zxlaiagent.multiagent.model.WorkflowError.from(error).reason());
        assertFalse(TimeoutNormalizingClientHttpRequestFactory.wrap(delegate) instanceof StreamingHttpOutputMessage);
    }
    @Test void sameTimerClassOtherMethodKeepsCancellation() throws Exception {
        var delegate = mock(ClientHttpRequest.class);
        var cancellation = timerCancellation();
        cancellation.setStackTrace(new StackTraceElement[]{new StackTraceElement(
            "org.springframework.http.client.JdkClientHttpRequest$TimeoutHandler", "cancel", "JdkClientHttpRequest.java", 234)});
        doAnswer(invocation -> { throw cancellation; }).when(delegate).execute();
        assertSame(cancellation, assertThrows(CancellationException.class,
            () -> TimeoutNormalizingClientHttpRequestFactory.wrap(delegate).execute()));
    }
}

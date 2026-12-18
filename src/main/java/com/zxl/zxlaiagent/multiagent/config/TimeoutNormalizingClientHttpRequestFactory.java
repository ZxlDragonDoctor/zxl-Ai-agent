package com.zxl.zxlaiagent.multiagent.config;

import org.springframework.http.*;
import org.springframework.http.client.*;
import java.io.*;
import java.net.URI;
import java.net.http.HttpTimeoutException;
import java.util.Map;
import java.util.concurrent.CancellationException;

/**
 * Spring Web 6.2.7 can leak a direct CancellationException from its read-timeout timer.
 * Normalize only that locked-version origin; caller cancellation remains cancellation.
 * Revalidate the origin when upgrading Spring. Delegates retain streaming and metadata.
 */
final class TimeoutNormalizingClientHttpRequestFactory implements ClientHttpRequestFactory {
    private final ClientHttpRequestFactory delegate;
    TimeoutNormalizingClientHttpRequestFactory(ClientHttpRequestFactory delegate) { this.delegate = delegate; }
    @Override public ClientHttpRequest createRequest(URI uri, HttpMethod method) throws IOException {
        return wrap(delegate.createRequest(uri, method));
    }
    static ClientHttpRequest wrap(ClientHttpRequest request) {
        return request instanceof StreamingHttpOutputMessage streaming
            ? new StreamingRequest(request, streaming) : new Request(request);
    }
    private static class Request implements ClientHttpRequest {
        private final ClientHttpRequest delegate;
        Request(ClientHttpRequest delegate) { this.delegate = delegate; }
        @Override public HttpMethod getMethod() { return delegate.getMethod(); }
        @Override public URI getURI() { return delegate.getURI(); }
        @Override public HttpHeaders getHeaders() { return delegate.getHeaders(); }
        @Override public Map<String,Object> getAttributes() { return delegate.getAttributes(); }
        @Override public OutputStream getBody() throws IOException { return delegate.getBody(); }
        @Override public ClientHttpResponse execute() throws IOException {
            try { return delegate.execute(); }
            catch (CancellationException cancellation) {
                for (StackTraceElement frame : cancellation.getStackTrace()) {
                    if (frame.getClassName().equals("org.springframework.http.client.JdkClientHttpRequest$TimeoutHandler")
                            && frame.getMethodName().equals("lambda$new$0")) {
                        // Do not put an internal timer cancellation in the cause chain: routing
                        // and execution control correctly interpret genuine cancellation there.
                        var timeout = new HttpTimeoutException("Request timed out");
                        timeout.addSuppressed(cancellation);
                        throw timeout;
                    }
                }
                throw cancellation;
            }
        }
    }
    private static final class StreamingRequest extends Request implements StreamingHttpOutputMessage {
        private final StreamingHttpOutputMessage streaming;
        StreamingRequest(ClientHttpRequest request, StreamingHttpOutputMessage streaming) {
            super(request); this.streaming = streaming;
        }
        @Override public void setBody(Body body) { streaming.setBody(body); }
    }
}

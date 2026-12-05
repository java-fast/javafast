package io.javafast.test

import com.sun.net.httpserver.Headers
import com.sun.net.httpserver.HttpContext
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpPrincipal
import io.javafast.JavaFast
import io.javafast.config.JavaFastConfig
import io.javafast.http.Context
import io.javafast.http.HttpMethod
import io.javafast.internal.ByteString
import io.javafast.internal.RequestContext
import io.javafast.transport.JdkHttpTransport
import io.javafast.transport.Transport
import io.javafast.transport.TransportBuffer

import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.charset.StandardCharsets
import java.util.function.Consumer
import java.util.function.Supplier

trait TestUtils implements Logger {

    static HttpClient client // shared in spec level
    JavaFast app // shared in method level

    def setupSpec() {
        printMethodStart()
    }

    def cleanupSpec() {
        if(client != null) {
            log("Closing HTTP client: ${client}")
            client.close()
        }
        printMethodEnd()
    }

    def cleanup() {
        if(app != null) {
            app.stop()
            println("${app} stopped")
        }
    }

    ByteString byteString(String value) {
        final TransportBuffer buffer = TransportBuffer.create(Math.max(value.length(), 64), 1);
        final TransportBuffer.Writer writer = buffer.writer();
        try {
            writer.read(new TransportBuffer.StringChannel(value))
        } catch (Exception e) {
            e.printStackTrace();
        }

        final ByteString bs = new ByteString(32)
        bs.reset(writer.reader(), 0, writer.totalWritten());
        return bs;
    }

    TransportBuffer.Reader reader(String value) {
        final TransportBuffer buffer = TransportBuffer.create(Math.max(value.length(), 64), 1);
        final TransportBuffer.Writer writer = buffer.writer();
        try {
            writer.read(new TransportBuffer.StringChannel(value))
        } catch (Exception e) {
            e.printStackTrace();
        }
        return writer.reader()
    }

    static class TestExchange extends HttpExchange {

        private final String method
        private final String uri
        int statusCode = -1
        boolean closed = false
        Headers requestHeaders = new Headers()
        InputStream requestBody
        ByteArrayOutputStream response = new ByteArrayOutputStream()

        TestExchange(String method, String uri, String requestBody) {
            this.method = method
            this.uri = uri
            if (requestBody == null) {
                this.requestBody = InputStream.nullInputStream()
            } else {
                this.requestBody = new ByteArrayInputStream(requestBody.getBytes(StandardCharsets.UTF_8))
            }
        }

        @Override
        Headers getRequestHeaders() {
            return this.requestHeaders
        }

        @Override
        Headers getResponseHeaders() {
            return null
        }

        @Override
        URI getRequestURI() {
            return new URI(this.uri)
        }

        @Override
        String getRequestMethod() {
            return method
        }

        @Override
        HttpContext getHttpContext() {
            return null
        }

        @Override
        void close() {
            this.closed = true
        }

        @Override
        InputStream getRequestBody() {
            return this.requestBody
        }

        @Override
        OutputStream getResponseBody() {
            return response
        }

        @Override
        void sendResponseHeaders(int rCode, long responseLength) throws IOException {

        }

        @Override
        InetSocketAddress getRemoteAddress() {
            return null
        }

        @Override
        int getResponseCode() {
            return this.statusCode
        }

        @Override
        InetSocketAddress getLocalAddress() {
            return null
        }

        @Override
        String getProtocol() {
            return null
        }

        @Override
        Object getAttribute(String name) {
            return null
        }

        @Override
        void setAttribute(String name, Object value) {

        }

        @Override
        void setStreams(InputStream i, OutputStream o) {

        }

        @Override
        HttpPrincipal getPrincipal() {
            return null
        }

        String responseText() {
            return response.toString("UTF-8")
        }

    }

    TestExchange exchange(String method, String uri, String body = null) {
        def exchange = new TestExchange(method, uri, body)
        exchange.requestHeaders.add('Host', 'localhost') // host header is mandatory
        return exchange
    }

    Context contextOf(HttpMethod method, String uri) {
        def ctx = new RequestContext()
        ctx.method = method
        ctx.decoder.target.reset(reader(uri), 0, uri.length())
        return ctx
    }

    JavaFast create(int port, Supplier<Transport> transportFactory, Consumer<JavaFastConfig> config) {
        try {
            return app = JavaFast.create {
                it.transport.factory(transportFactory)
                config.accept(it)
            }.start(port)
        } finally {
            println("${app} started")
        }
    }

    JavaFast create(Consumer<JavaFastConfig> config) {
        def transportFactory = () -> new JdkHttpTransport(TransportBuffer.create(1024, 1024))
        return create(8000, transportFactory, config)
    }

    HttpClient client() {
        if (client == null) {
            client = HttpClient.newHttpClient()
            log("Using HTTP client: ${client}")
        }
        return client
    }

    HttpResponse<String> get(String url, int port = 8000) {
        return client().send(
          HttpRequest.newBuilder(URI.create("http://localhost:${port}${url}")).GET().build(),
          HttpResponse.BodyHandlers.ofString()
        )
    }

    HttpResponse<String> get(String url, Map<String, String> headers, int port = 8000) {
        def request = HttpRequest.newBuilder(URI.create("http://localhost:${port}${url}")).GET()
        headers.each { key, value ->
            request.header(key, value)
        }
        return client().send(request.build(), HttpResponse.BodyHandlers.ofString())
    }

    HttpResponse<Object> head(String url, int port = 8000) {
        return client().send(
          HttpRequest.newBuilder(URI.create("http://localhost:${port}${url}")).HEAD().build(),
          HttpResponse.BodyHandlers.discarding()
        )
    }

    HttpResponse<String> post(String url, String body, int port = 8000) {
        return client().send(
          HttpRequest.newBuilder(URI.create("http://localhost:${port}${url}")).POST(HttpRequest.BodyPublishers.ofString(body)).build(),
          HttpResponse.BodyHandlers.ofString()
        )
    }

    HttpResponse<String> post(String url, String body, Map<String, String> headers, int port = 8000) {
        def request = HttpRequest.newBuilder(URI.create("http://localhost:${port}${url}")).POST(HttpRequest.BodyPublishers.ofString(body))
        headers.each { key, value ->
            request.header(key, value)
        }
        return client().send(request.build(), HttpResponse.BodyHandlers.ofString())
    }

}

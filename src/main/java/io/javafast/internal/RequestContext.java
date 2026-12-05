package io.javafast.internal;

import io.javafast.config.AppData;
import io.javafast.http.*;
import io.javafast.json.JsonMapper;
import io.javafast.plugin.ContextPlugin;
import io.javafast.transport.HttpRequestDecoder;
import io.javafast.transport.SocketInfo;
import io.javafast.transport.TransportBuffer;
import io.javafast.validation.BodyValidator;
import io.javafast.validation.Validator;

import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Type;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * Internal request context
 */
final class RequestContext implements Context {

    private static final byte CR = '\r';
    private static final byte LF = '\n';
    private static final byte COLON = ':';
    private static final byte SPACE = ' ';
    private static final byte[] HTTP_1_1_ = "HTTP/1.1 ".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] CONTENT_LENGTH_ = "Content-Length: ".getBytes(StandardCharsets.US_ASCII);

    private final HttpRequestDecoder decoder = new HttpRequestDecoder();

    private SocketInfo socket;
    private TransportBuffer.Writer writer;
    private TransportBuffer.Reader reader;

    private boolean writingResponse;
    private boolean skipRemainingHandlers;

    private AppData appData;
    private String contextPath;

    private String ip;
    private HttpMethod method;
    private String path;
    private String queryString;
    private PathParams pathParamMap;
    private final StringMap requestHeaders = new StringMap(8);

    private int statusCode = HttpStatus.OK.code();
    private final StringMap responseHeaders = new StringMap(8);
    private String responseBody;
    private byte[] responseBodyBytes;
    private InputStream responseBodyInputStream;
    private int responseContentLength;
    private final TransportBufferOutputStream responseBodyOutputStream = new TransportBufferOutputStream();

    final RouterState routerState = new RouterState(); // re-used by the dispatcher
    final AtomicBoolean occupied = new AtomicBoolean(); // CAS set by VTs

    private void ensureRequestReadable() {
        if (this.writingResponse) {
            throw RequestConsumedException.get();
        }
    }

    private Map<String, String> getHeaders() {
        final int count = this.decoder.getHeadersCount();
        if (count == 0) return Collections.emptyMap();
        if (count == this.requestHeaders.size()) {
            return this.requestHeaders.toMap();
        }
        ensureRequestReadable();
        for (int i = 0; i < count; i++) {
            final String name = this.decoder.getHeaderName(i);
            final int j = i;
            this.requestHeaders.computeIfAbsent(name, _ -> this.decoder.getHeader(j));
        }
        return this.requestHeaders.toMap();
    }

    void reset(SocketInfo socket, TransportBuffer.Writer writer, AppData appData, String contextPath) {
        this.socket = socket;
        this.writer = writer;
        this.reader = writer.reader();
        this.appData = appData;
        this.contextPath = contextPath;

        this.writingResponse = false;
        this.skipRemainingHandlers = false;

        this.ip = null;
        this.method = null;
        this.path = null;
        this.queryString = null;
        this.pathParamMap = null;
        this.requestHeaders.clear();
        this.responseBody = null;
        this.responseBodyBytes = null;
        this.responseBodyInputStream = null;
        this.responseContentLength = -1;
        this.responseHeaders.clear();

        this.decoder.parse(this.reader);
    }

    @Override
    public int contentLength() {
        return this.decoder.getContentLength();
    }

    @Override
    public String contentType() {
        return header(Header.CONTENT_TYPE);
    }

    @Override
    public HttpMethod method() {
        if (this.method == null) {
            this.method = this.decoder.getMethod();
        }
        return this.method;
    }

    @Override
    public String path() {
        if (this.path == null) {
            final int index = target().indexOf('?');
            if (index == -1) {
                this.path = target().toString();
            } else {
                this.path = target().substring(0, index);
            }
        }
        return this.path;
    }

    @Override
    public int port() {
        return this.decoder.getPort();
    }

    @Override
    public String protocol() {
        // TODO refactor when we support HTTP/2 or other protocols
        return "HTTP/1.1";
    }

    @Override
    public String contextPath() {
        return this.contextPath;
    }

    @Override
    public String userAgent() {
        return "";
    }

    @Override
    public String characterEncoding() {
        return "";
    }

    @Override
    public String url() {
        return scheme() + "://" + host() + "/" + path();
    }

    @Override
    public String fullUrl() {
        return scheme() + "://" + host() + "/" + path() + "?" + queryString();
    }

    @Override
    public String scheme() {
        // TODO refactor based on TLS or not, and maybe based on X-Forwarded-Proto header
        return "http";
    }

    @Override
    public String host() {
        return this.decoder.getHost();
    }

    @Override
    public String ip() {
        if (this.ip == null) {
            if (this.socket.trustedProxy()) { // check proxy headers first
                this.ip = header(Header.X_FORWARDED_FOR);
            } else {
                this.ip = this.socket.remoteAddress().getAddress().getHostAddress();
            }
        }
        return this.ip;
    }

    @Override
    public String remoteAddress() {
        return this.socket.remoteAddress().getAddress().getHostAddress();
    }

    @Override
    public int remotePort() {
        return this.socket.remoteAddress().getPort();
    }

    @Override
    public String queryString() {
        if (this.queryString == null) {
            final int index = target().indexOf('?');
            if (index == -1) {
                this.queryString = "";
            } else {
                this.queryString = target().substring(index + 1, target().length());
            }
        }
        return this.queryString;
    }

    @Override
    public <T> T appData(String key) {
        return this.appData.get(key);
    }

    @Override
    public JsonMapper jsonMapper() {
        return null;
    }

    @Override
    public <T> T with(Class<? extends ContextPlugin<?, T>> pluginClass) {
        return null;
    }

    @Override
    public String body() {
        ensureRequestReadable();
        return this.decoder.getBodyAsString();
    }

    @Override
    public byte[] bodyAsBytes() {
        ensureRequestReadable();
        return this.decoder.getBody();
    }

    @Override
    public <T> T bodyAsClass(Type type) {
        ensureRequestReadable();
        // TODO json mapping to the type
        return null;
    }

    @Override
    public <T> T bodyAsClass(Class<T> type) {
        ensureRequestReadable();
        // TODO json mapping to the type
        return null;
    }

    @Override
    public <T> T bodyStreamAsClass(Type type) {
        ensureRequestReadable();
        // TODO json mapping to the type
        return null;
    }

    @Override
    public InputStream bodyInputStream() {
        ensureRequestReadable();
        // TODO request body input stream, maybe TransportBufferInputStream?
        return null;
    }

    @Override
    public <T> BodyValidator<T> bodyValidator(Class<T> type) {
        return null;
    }

    @Override
    public String formParam(String key) {
        return "";
    }

    @Override
    public <T> Validator<T> formParamAsClass(String key, Class<T> type) {
        return null;
    }

    @Override
    public List<String> formParams(String key) {
        return List.of();
    }

    @Override
    public <T> Validator<List<T>> formParamsAsClass(String key, Class<T> type) {
        return null;
    }

    @Override
    public Map<String, List<String>> formParamMap() {
        return Map.of();
    }

    @Override
    public String pathParam(int index) {
        return this.pathParamMap.get(index);
    }

    @Override
    public String pathParam(String key) {
        return this.pathParamMap.get(key);
    }

    @Override
    public <T> Validator<T> pathParamAsClass(String key, Class<T> type) {
        return null;
    }

    @Override
    public Map<String, String> pathParamMap() {
        return this.pathParamMap.get();
    }

    @Override
    public String queryParam(String key) {
        return "";
    }

    @Override
    public <T> Validator<T> queryParamAsClass(String key, Class<T> type) {
        return null;
    }

    @Override
    public List<String> queryParams(String key) {
        return List.of();
    }

    @Override
    public <T> Validator<List<T>> queryParamsAsClass(String key, Class<T> type) {
        return null;
    }

    @Override
    public Map<String, List<String>> queryParamMap() {
        return Map.of();
    }

    @Override
    public void attribute(String key, Object value) {

    }

    @Override
    public <T> T attribute(String key) {
        return null;
    }

    @Override
    public <T> T attributeOrCompute(String key, Function<Context, T> callback) {
        return null;
    }

    @Override
    public Map<String, Object> attributeMap() {
        return Map.of();
    }

    @Override
    public String header(int index) {
        if (index < 0 || index >= this.decoder.getHeadersCount()) {
            return null;
        }
        ensureRequestReadable();
        return this.decoder.getHeader(index);
    }

    @Override
    public String header(String name) {
        ensureRequestReadable();
        return this.requestHeaders.computeIfAbsent(name, this.decoder::getHeader);
    }

    @Override
    public <T> Validator<T> headerAsClass(String name, Class<T> type) {
        ensureRequestReadable();
        // TODO json mapping to the type
        return null;
    }

    @Override
    public Map<String, String> headerMap() {
        return Map.copyOf(getHeaders()); // unmodifiable copy protection
    }

    @Override
    public String cookie(String name) {
        return "";
    }

    @Override
    public Map<String, String> cookieMap() {
        return Map.of();
    }

    @Override
    public String basicAuthCredentials() {
        return "";
    }

    @Override
    public boolean isMultipart() {
        return false;
    }

    @Override
    public boolean isMultipartFormData() {
        return false;
    }

    @Override
    public boolean isFormUrlencoded() {
        return false;
    }

    @Override
    public boolean isJson() {
        return false;
    }

    @Override
    public UploadedFile uploadedFile(String name) {
        return null;
    }

    @Override
    public List<UploadedFile> uploadedFiles(String name) {
        return List.of();
    }

    @Override
    public List<UploadedFile> uploadedFiles() {
        return List.of();
    }

    @Override
    public Map<String, List<UploadedFile>> uploadedFileMap() {
        return Map.of();
    }

    @Override
    public Charset responseCharset() {
        return null;
    }

    @Override
    public OutputStream outputStream() {
        this.writingResponse = true;
        // TODO calculate line + headers offset
        // TODO return the body slice of TransportBufferOutputStream
        return null;
    }

    @Override
    public Context result(String value) {
        this.responseBody = value;
        this.responseBodyBytes = null;
        this.responseBodyInputStream = null;
        this.responseContentLength = TransportBuffer.Writer.utf8Length(value);
        return this;
    }

    @Override
    public Context result(byte[] bytes) {
        this.responseBody = null;
        this.responseBodyBytes = bytes; // unsafe, no copy
        this.responseBodyInputStream = null;
        this.responseContentLength = bytes.length;
        return this;
    }

    @Override
    public Context result(InputStream stream) {
        this.responseBody = null;
        this.responseBodyBytes = null;
        this.responseBodyInputStream = stream;
        this.responseContentLength = -1; // will be set while writing
        return this;
    }

    @Override
    public String result() {
        return this.responseBody;
    }

    @Override
    public InputStream resultInputStream() {
        return this.responseBodyInputStream;
    }

    @Override
    public Context contentType(String contentType) {
        return header("Content-Type", contentType);
    }

    @Override
    public Context header(String name, String value) {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(value, "value");
        // TODO check is tChar?
        if (name.indexOf('\r') >= 0 || name.indexOf('\n') >= 0 || value.indexOf('\r') >= 0 || value.indexOf('\n') >= 0) {
            throw new IllegalArgumentException("Invalid HTTP header");
        }
        this.responseHeaders.put(name, value);
        return this;
    }

    @Override
    public Context addHeader(String name, String value) {
        // TODO handle multi-value headers?
        return header(name, value);
    }

    @Override
    public Context removeHeader(String name) {
        this.responseHeaders.remove(name);
        return this;
    }

    @Override
    public Context redirect(String location, HttpStatus status) {
        return null;
    }

    @Override
    public Context status(HttpStatus status) {
        this.statusCode = status.code();
        return this;
    }

    @Override
    public Context status(int status) {
        this.statusCode = status;
        return this;
    }

    @Override
    public HttpStatus status() {
        return HttpStatus.forStatus(this.statusCode);
    }

    @Override
    public int statusCode() {
        return this.statusCode;
    }

    @Override
    public Context cookie(String name, String value) {
        return null;
    }

    @Override
    public Context cookie(String name, String value, int maxAge) {
        return null;
    }

    @Override
    public Context cookie(Cookie cookie) {
        return null;
    }

    @Override
    public Context removeCookie(String name, String path) {
        return null;
    }

    @Override
    public Context json(Object object, Type type) {
        return null;
    }

    @Override
    public Context jsonStream(Object object, Type type) {
        return null;
    }

    @Override
    public void writeJsonStream(Stream<?> stream) {

    }

    @Override
    public Context skipRemainingHandlers() {
        this.skipRemainingHandlers = true;
        return this;
    }

    ByteString target() {
        return this.decoder.getTarget();
    }

    boolean isSkipRemainingHandlers() {
        return this.skipRemainingHandlers;
    }

    void setPathParamMap(PathParams pathParamMap) {
        this.pathParamMap = pathParamMap;
    }

    void writeResponse() throws Exception {
        if (this.writer == null) {
            return;
        }
        this.writingResponse = true;
        this.reader.reset();
        this.reader.limit(-1); // remove limit
        this.responseBodyOutputStream.reset(this.writer);
        // write status line
        this.writer.writeBytes(HTTP_1_1_);
        this.writer.writeBytes(status().getWireBytes());
        this.writer.writeByte(CR);
        this.writer.writeByte(LF);
        for (int i = 0, size = this.responseHeaders.size(); i < size; i++) {
            final String key = this.responseHeaders.keyAt(i);
            final String value = this.responseHeaders.valueAt(i);
            this.writer.writeAscii(key);
            this.writer.writeByte(COLON);
            this.writer.writeByte(SPACE);
            this.writer.writeAscii(value);
            this.writer.writeByte(CR);
            this.writer.writeByte(LF);
        }
        if (this.method == HttpMethod.HEAD
            || this.statusCode == 204
            || this.statusCode == 304
        ) { // empty body cases
            this.writer.writeByte(CR);
            this.writer.writeByte(LF);
            return;
        }
        if (this.responseContentLength > -1) {
            this.writer.writeBytes(CONTENT_LENGTH_);
            this.writer.writeIntAscii(this.responseContentLength);
            this.writer.writeByte(CR);
            this.writer.writeByte(LF);
        } else {
            // TODO write chunked
        }
        this.writer.writeByte(CR);
        this.writer.writeByte(LF);
        if (this.responseBody != null) {
            this.writer.writeUtf8(this.responseBody);
        }
        if (this.responseBodyBytes != null) {
            this.writer.writeBytes(this.responseBodyBytes);
        }
        final InputStream stream;
        if ((stream = resultInputStream()) != null) {
            try (stream; final var out = this.responseBodyOutputStream) {
                stream.transferTo(out);
            }
        }
    }

}

package io.javafast.http;

import io.javafast.json.JsonMapper;
import io.javafast.plugin.ContextPlugin;
import io.javafast.validation.BodyValidator;
import io.javafast.validation.Validator;

import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Type;
import java.nio.charset.Charset;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * Request/response context exposed to application handlers.
 */
public interface Context {

    /**
     * content length of the request body
     */
    int contentLength();

    /**
     * content type of the request
     */
    String contentType();

    /**
     * HTTP method of the request
     */
    HttpMethod method();

    /**
     * Path of the request
     */
    String path();

    /**
     * port of the request, parsed from Host header, or 0 if not specified
     */
    int port();

    /**
     * protocol of the request, e.g. "http" or "https"
     */
    String protocol();

    /**
     * context path of the request, e.g. "/api" if the request is "/api/users/42"
     */
    String contextPath();

    String userAgent();

    String characterEncoding();

    String url();

    String fullUrl();

    String scheme();

    String host();

    /**
     * Returns the IP address of the client.
     * If the application is behind a proxy, this method considers headers like "X-Forwarded-For" to obtain the original client IP
     */
    String ip();

    /**
     * Retrieves the IP address from the underlying transport layer, which may be influenced by proxies or load balancers
     */
    String remoteAddress();

    /**
     * Retrieves the port number from the underlying transport layer, which may be influenced by proxies or load balancers
     */
    int remotePort();

    String queryString();

    // Application data / extensions
    <T> T appData(String key);

    JsonMapper jsonMapper();

    <T> T with(Class<? extends ContextPlugin<?, T>> pluginClass);

    // Request body
    String body();

    byte[] bodyAsBytes();

    <T> T bodyAsClass(Type type);

    <T> T bodyAsClass(Class<T> type);

    <T> T bodyStreamAsClass(Type type);

    InputStream bodyInputStream();

    <T> BodyValidator<T> bodyValidator(Class<T> type);

    // Parameters
    String formParam(String key);

    <T> Validator<T> formParamAsClass(String key, Class<T> type);

    List<String> formParams(String key);

    <T> Validator<List<T>> formParamsAsClass(String key, Class<T> type);

    Map<String, List<String>> formParamMap();

    String pathParam(int index);

    String pathParam(String key);

    <T> Validator<T> pathParamAsClass(String key, Class<T> type);

    Map<String, String> pathParamMap();

    String queryParam(String key);

    <T> Validator<T> queryParamAsClass(String key, Class<T> type);

    List<String> queryParams(String key);

    <T> Validator<List<T>> queryParamsAsClass(String key, Class<T> type);

    Map<String, List<String>> queryParamMap();

    // Request attributes
    void attribute(String key, Object value);

    <T> T attribute(String key);

    <T> T attributeOrCompute(String key, Function<Context, T> callback);

    Map<String, Object> attributeMap();

    // Headers / cookies

    /**
     * Get header value by index, usually faster than header(String)
     */
    String header(int index);

    String header(String name);

    <T> Validator<T> headerAsClass(String name, Class<T> type);

    Map<String, String> headerMap();

    String cookie(String name);

    Map<String, String> cookieMap();

    String basicAuthCredentials();

    // Multipart
    boolean isMultipart();

    boolean isMultipartFormData();

    boolean isFormUrlencoded();

    boolean isJson();

    UploadedFile uploadedFile(String name);

    List<UploadedFile> uploadedFiles(String name);

    List<UploadedFile> uploadedFiles();

    Map<String, List<UploadedFile>> uploadedFileMap();

    // Response
    Charset responseCharset();

    OutputStream outputStream();

    Context result(String value);

    Context result(byte[] bytes);

    Context result(InputStream stream);

    String result();

    InputStream resultInputStream();

    Context contentType(String contentType);

    Context header(String name, String value);

    Context addHeader(String name, String value);

    Context removeHeader(String name);

    Context redirect(String location, HttpStatus status);

    default Context redirect(String location) {
        return redirect(location, HttpStatus.FOUND);
    }

    Context status(HttpStatus status);

    Context status(int status);

    HttpStatus status();

    int statusCode();

    Context cookie(String name, String value);

    Context cookie(String name, String value, int maxAge);

    Context cookie(Cookie cookie);

    Context removeCookie(String name, String path);

    default Context removeCookie(String name) {
        return removeCookie(name, "/");
    }

    Context json(Object object, Type type);

    default Context json(Object object) {
        return json(object, object.getClass());
    }

    Context jsonStream(Object object, Type type);

    default Context jsonStream(Object object) {
        return jsonStream(object, object.getClass());
    }

    void writeJsonStream(Stream<?> stream);

    default Context html(String html) {
        return contentType(ContentType.HTML).result(html);
    }

    /**
     * Stop executing remaining handlers for this request.
     */
    Context skipRemainingHandlers();
}

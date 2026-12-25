package com.easypost.http;

import com.easypost.Constants;
import com.easypost.EasyPost;
import com.easypost.exception.APIException;
import com.easypost.exception.API.BadRequestError;
import com.easypost.exception.API.EncodingError;
import com.easypost.exception.API.ForbiddenError;
import com.easypost.exception.API.GatewayTimeoutError;
import com.easypost.exception.API.HttpError;
import com.easypost.exception.API.InternalServerError;
import com.easypost.exception.API.InvalidRequestError;
import com.easypost.exception.API.JsonError;
import com.easypost.exception.API.MethodNotAllowedError;
import com.easypost.exception.API.NotFoundError;
import com.easypost.exception.API.PaymentError;
import com.easypost.exception.API.RateLimitError;
import com.easypost.exception.API.RedirectError;
import com.easypost.exception.API.ServiceUnavailableError;
import com.easypost.exception.API.TimeoutError;
import com.easypost.exception.API.UnauthorizedError;
import com.easypost.exception.API.UnknownApiError;
import com.easypost.exception.General.MissingParameterError;
import com.easypost.hooks.RequestHookResponses;
import com.easypost.hooks.ResponseHookResponses;
import com.easypost.model.EasyPostResource;
import com.easypost.service.EasyPostClient;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import lombok.Generated;

import javax.net.ssl.HttpsURLConnection;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UnsupportedEncodingException;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.HttpURLConnection;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLEncoder;
import java.net.URLStreamHandler;
import java.nio.charset.Charset;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public abstract class Requestor {
    public enum RequestMethod {
        GET,
        POST,
        DELETE,
        PUT
    }

    private static final String DNS_CACHE_TTL_PROPERTY_NAME = "networkaddress.cache.ttl";
    private static final String CUSTOM_URL_STREAM_HANDLER_PROPERTY_NAME = "com.easypost.net.customURLStreamHandler";
    private static final int RESPONSE_READ_BUFFER_SIZE = 8192;
    private static final String API_KEY_REDACTION_MASK = "****";
    private static final int API_KEY_VISIBLE_CHARACTERS = 4;

    private static String urlEncodePair(final String key, final String value) throws UnsupportedEncodingException {
        return String.format("%s=%s", URLEncoder.encode(key, Constants.Http.CHARSET),
                URLEncoder.encode(value, Constants.Http.CHARSET));
    }

    /**
     * Set the header of the HTTP request.
     *
     * @param apiKey API of this HTTP request.
     * @return HTTP header
     * @throws MissingParameterError When the request fails.
     */
    private static Map<String, String> generateHeaders(String apiKey) throws MissingParameterError {
        Map<String, String> headers = new HashMap<String, String>();
        headers.put("Accept-Charset", Constants.Http.CHARSET);
        headers.put("User-Agent",
                String.format("EasyPost/v2 JavaClient/%s Java/%s OS/%s OSVersion/%s OSArch/%s " + "Implementation/%s",
                        EasyPost.VERSION, System.getProperty("java.version"),
                        convertSpaceToHyphen(System.getProperty("os.name")), System.getProperty("os.version"),
                        convertSpaceToHyphen(System.getProperty("os.arch")),
                        convertSpaceToHyphen(System.getProperties().getProperty("java.vm.name"))));

        headers.put("Authorization", String.format("Bearer %s", apiKey));

        return headers;
    }

    /**
     * Set the header passed to request and response hooks. This is a copy of the HTTP request header with the
     * API key redacted to its last four characters, so hooks never receive the full API key.
     *
     * @param apiKey API of this HTTP request.
     * @return HTTP header with the API key redacted.
     * @throws MissingParameterError When the request fails.
     */
    private static Map<String, String> generateHookHeaders(String apiKey) throws MissingParameterError {
        Map<String, String> headers = generateHeaders(apiKey);
        headers.put("Authorization", String.format("Bearer %s", redactApiKey(apiKey)));

        return headers;
    }

    /**
     * Redact an API key so only its last four characters are visible.
     *
     * @param apiKey API key to redact.
     * @return Redacted API key.
     */
    private static String redactApiKey(String apiKey) {
        // Fully mask keys too short to hide most of their characters.
        if (apiKey == null || apiKey.length() <= API_KEY_VISIBLE_CHARACTERS * 2) {
            return API_KEY_REDACTION_MASK;
        }

        return API_KEY_REDACTION_MASK + apiKey.substring(apiKey.length() - API_KEY_VISIBLE_CHARACTERS);
    }

    /**
     * Convert space to hyphen.
     *
     * @param string Input string.
     * @return String that has hyphen instead of space.
     */
    private static String convertSpaceToHyphen(String string) {
        return string.replace(' ', '-');
    }

    /**
     * Create connection to EasyPost API endpoint.
     *
     * @param url    URL of the HTTP request.
     * @param client EasyPostClient object.
     * @param method Method of the API request.
     * @return HttpsURLConnection
     * @throws IOException           If the connection cannot be opened.
     * @throws MissingParameterError If the connection headers cannot be generated.
     */
    private static javax.net.ssl.HttpsURLConnection createEasyPostConnection(final String url,
            final EasyPostClient client,
            final String method)
            throws IOException, MissingParameterError {
        HttpsURLConnection conn = null;
        String customURLStreamHandlerClassName = System.getProperty(CUSTOM_URL_STREAM_HANDLER_PROPERTY_NAME, null);
        if (customURLStreamHandlerClassName != null) {
            // instantiate the custom handler provided
            try {
                @SuppressWarnings("unchecked")
                Class<URLStreamHandler> clazz = (Class<URLStreamHandler>) Class
                        .forName(customURLStreamHandlerClassName);
                Constructor<URLStreamHandler> constructor = clazz.getConstructor();
                URLStreamHandler customHandler = constructor.newInstance();
                URL urlObj = new URL(null, url, customHandler);
                conn = (javax.net.ssl.HttpsURLConnection) urlObj.openConnection();
            } catch (ClassNotFoundException | SecurityException | NoSuchMethodException | IllegalArgumentException
                    | InstantiationException | IllegalAccessException | InvocationTargetException e) {
                throw new IOException(e);
            }
        } else if (EasyPost._vcrUrlFunction != null) {
            conn = EasyPost._vcrUrlFunction.apply(url);
        } else {
            URL urlObj = new URL(null, url);
            conn = (javax.net.ssl.HttpsURLConnection) urlObj.openConnection();
        }
        conn.setConnectTimeout(client.getConnectionTimeoutMilliseconds());
        conn.setRequestMethod(method);
        conn.setReadTimeout(client.getReadTimeoutMilliseconds());

        conn.setUseCaches(false);
        for (Map.Entry<String, String> header : generateHeaders(client.getApiKey()).entrySet()) {
            conn.setRequestProperty(header.getKey(), header.getValue());
        }

        return conn;
    }

    /**
     * Set the property to the HttpsURLConnection for Post and Put methods.
     *
     * @param conn EasyPost HttpsURLConnection
     * @param body Input body
     * @return HttpsURLConnection
     * @throws IOException When the request fails.
     */
    private static javax.net.ssl.HttpsURLConnection writeBody(final javax.net.ssl.HttpsURLConnection conn,
            final JsonObject body) throws IOException {
        if (body != null) {
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json");
            OutputStream output = null;
            try {
                output = conn.getOutputStream();
                String jsonString = body.toString();
                output.write(jsonString.getBytes(Constants.Http.CHARSET));
            } finally {
                if (output != null) {
                    output.close();
                }
            }
        }
        return conn;
    }

    /**
     * Create GET HTTP request connection.
     *
     * @param url    URL of the HTTP request.
     * @param query  Query of the HTTP request.
     * @param client EasyPostClient object.
     * @return HttpsURLConnection object.
     * @throws IOException           If the connection cannot be opened.
     * @throws MissingParameterError If the connection headers cannot be generated.
     */
    private static javax.net.ssl.HttpsURLConnection createGetConnection(final String url, final String query,
            final EasyPostClient client)
            throws IOException, MissingParameterError {
        String getURL = url;
        if (query != null) {
            getURL = String.format("%s?%s", url, query);
        }
        return createEasyPostConnection(getURL, client, "GET");
    }

    /**
     * Create POST HTTP request connection.
     *
     * @param url    URL of the HTTP request.
     * @param body   Body of the HTTP request.
     * @param client EasyPostClient object.
     * @return HttpsURLConnection object.
     * @throws IOException           If the connection cannot be opened.
     * @throws MissingParameterError If the connection headers cannot be generated.
     */
    private static javax.net.ssl.HttpsURLConnection createPostConnection(final String url, final JsonObject body,
            final EasyPostClient client)
            throws IOException, MissingParameterError {
        javax.net.ssl.HttpsURLConnection conn = createEasyPostConnection(url, client, "POST");
        conn = writeBody(conn, body);
        return conn;
    }

    /**
     * Create DELETE HTTP request connection.
     *
     * @param url    URL of the HTTP request.
     * @param query  Query of the HTTP request.
     * @param client EasyPostClient object.
     * @return HttpsURLConnection object.
     * @throws IOException           If the connection cannot be opened.
     * @throws MissingParameterError If the connection headers cannot be generated.
     */
    private static javax.net.ssl.HttpsURLConnection createDeleteConnection(final String url, final String query,
            final EasyPostClient client)
            throws IOException, MissingParameterError {
        String deleteUrl = url;
        if (query != null) {
            deleteUrl = String.format("%s?%s", url, query);
        }
        return createEasyPostConnection(deleteUrl, client, "DELETE");
    }

    /**
     * Create PUT HTTP request connection.
     *
     * @param url    URL of the HTTP request.
     * @param body   Body of the HTTP request.
     * @param client EasyPostClient object.
     * @return HttpsURLConnection object.
     * @throws IOException           If the connection cannot be opened.
     * @throws MissingParameterError If the connection headers cannot be generated.
     */
    private static javax.net.ssl.HttpsURLConnection createPutConnection(final String url, final JsonObject body,
            final EasyPostClient client)
            throws IOException, MissingParameterError {
        javax.net.ssl.HttpsURLConnection conn = createEasyPostConnection(url, client, "PUT");
        conn = writeBody(conn, body);
        return conn;
    }

    /**
     * Create body for the HTTP request.
     *
     * @param params Map of parameter for the HTTP request body.
     * @return JsonObject of the Map object.
     */
    private static JsonObject createBody(final Map<String, Object> params) {
        // this is a hack to fix a broken concept:
        // https://github.com/google/gson/issues/1080
        // noinspection rawtypes,unchecked
        JsonElement jsonElement = Constants.Http.GSON.toJsonTree(new HashMap<>(params));
        JsonObject jsonObject = jsonElement.getAsJsonObject();
        return jsonObject;
    }

    /**
     * Create query for the HTTP request.
     *
     * @param params Map of parameter for the HTTP request body.
     * @return Query string of the Map object.
     * @throws UnsupportedEncodingException When the request fails.
     */
    private static String createQuery(final Map<String, Object> params) throws UnsupportedEncodingException {
        Map<String, String> flatParams = flattenParams(params);
        StringBuilder queryStringBuilder = new StringBuilder();
        for (Map.Entry<String, String> entry : flatParams.entrySet()) {
            queryStringBuilder.append("&");
            queryStringBuilder.append(urlEncodePair(entry.getKey(), entry.getValue()));
        }
        if (queryStringBuilder.length() > 0) {
            queryStringBuilder.deleteCharAt(0);
        }
        return queryStringBuilder.toString();
    }

    private static Map<String, String> flattenParams(final Map<String, Object> params) {
        if (params == null) {
            return new HashMap<String, String>();
        }
        Map<String, String> flatParams = new HashMap<String, String>();
        for (Map.Entry<String, Object> entry : params.entrySet()) {
            String key = entry.getKey();
            Object value = entry.getValue();
            if (value instanceof Map<?, ?>) {
                Map<String, Object> flatNestedMap = new HashMap<String, Object>();
                Map<?, ?> nestedMap = (Map<?, ?>) value;
                for (Map.Entry<?, ?> nestedEntry : nestedMap.entrySet()) {
                    flatNestedMap.put(String.format("%s[%s]", key, nestedEntry.getKey()), nestedEntry.getValue());
                }
                flatParams.putAll(flattenParams(flatNestedMap));
            } else if (value instanceof List) {
                Map<String, Object> flatNestedMap = new HashMap<String, Object>();
                List<?> nestedList = (List<?>) value;
                for (int i = 0; i < nestedList.size(); i++) {
                    flatNestedMap.put(String.format("%s[%s]", key, i), nestedList.get(i));
                    flatParams.putAll(flattenParams(flatNestedMap));
                }
            } else if (value instanceof EasyPostResource) {
                flatParams.put(String.format("%s[%s]", key, "id"), value.toString());

            } else if (value != null) {
                flatParams.put(key, value.toString());
            }
        }

        return flatParams;
    }

    /**
     * Get response body from the InputStream, reading at most
     * {@link Constants.Http#MAX_RESPONSE_BODY_BYTES} bytes.
     *
     * @param responseStream The InputStream from the response body.
     * @param contentLength  The declared Content-Length of the response, or -1 if unknown.
     * @return InputStream in string value.
     * @throws IOException When the request fails.
     * @throws HttpError   When the response body exceeds the maximum allowed size.
     */
    protected static String getResponseBody(final InputStream responseStream, final long contentLength)
            throws IOException, HttpError {
        if (responseStream == null) {
            return "";
        }

        try {
            // Reject a declared oversized body before reading anything. The limit is still enforced while
            // reading below, since Content-Length may be missing or wrong.
            if (contentLength > Constants.Http.MAX_RESPONSE_BODY_BYTES) {
                throw responseBodyTooLargeError();
            }

            ByteArrayOutputStream body = new ByteArrayOutputStream();
            byte[] buffer = new byte[RESPONSE_READ_BUFFER_SIZE];
            long totalBytesRead = 0;
            int bytesRead = responseStream.read(buffer);
            while (bytesRead != -1) {
                totalBytesRead += bytesRead;
                if (totalBytesRead > Constants.Http.MAX_RESPONSE_BODY_BYTES) {
                    throw responseBodyTooLargeError();
                }
                body.write(buffer, 0, bytesRead);
                bytesRead = responseStream.read(buffer);
            }

            return body.toString(Constants.Http.CHARSET);
        } finally {
            responseStream.close();
        }
    }

    /**
     * Build the error thrown when a response body exceeds the maximum allowed size.
     *
     * @return HttpError object.
     */
    private static HttpError responseBodyTooLargeError() {
        return new HttpError(String.format(Constants.ErrorMessages.RESPONSE_BODY_TOO_LARGE,
                Constants.Http.MAX_RESPONSE_BODY_BYTES));
    }

    /**
     * Make URL connection request based on the API method.
     *
     * @param method API method.
     * @param url    URL of the HTTP request.
     * @param query  Query string of the HTTP request.
     * @param body   Body of the HTTP request.
     * @param client EasyPostClient object
     * @return EasyPostResponse object.
     * @throws HttpError if the HTTP connection cannot be made.
     */
    private static EasyPostResponse makeURLConnectionRequest(final RequestMethod method, final String url,
            final String query, final JsonObject body,
            final EasyPostClient client) throws HttpError {
        javax.net.ssl.HttpsURLConnection conn = null;
        try {
            switch (method) {
                case GET:
                    conn = createGetConnection(url, query, client);
                    break;
                case POST:
                    conn = createPostConnection(url, body, client);
                    break;
                case PUT:
                    conn = createPutConnection(url, body, client);
                    break;
                case DELETE:
                    conn = createDeleteConnection(url, query, client);
                    break;
                default:
                    throw new HttpError(
                            String.format("Unrecognized HTTP method %s. Please contact EasyPost at %s.", method,
                                    Constants.EASYPOST_SUPPORT_EMAIL));
            }
            conn.connect(); // This line is crucial for getting VCR to work
            // (triggers internal pre-request processing needed for VCR)
            int rCode = conn.getResponseCode(); // sends the request
            String rBody = null;
            if (rCode == HttpURLConnection.HTTP_NO_CONTENT) {
                rBody = "";
            } else if (rCode >= HttpURLConnection.HTTP_OK && rCode < HttpURLConnection.HTTP_MULT_CHOICE) {
                rBody = getResponseBody(conn.getInputStream(), conn.getContentLengthLong());
            } else {
                rBody = getResponseBody(conn.getErrorStream(), conn.getContentLengthLong());
            }
            return new EasyPostResponse(rCode, rBody);
        } catch (MissingParameterError e) {
            throw new HttpError(String.format(
                    "Could not build EasyPost API request. If this problem persists, please contact us at %s.",
                    Constants.EASYPOST_SUPPORT_EMAIL));
        } catch (IOException e) {
            throw new HttpError(String.format("Could not connect to EasyPost (%s). " +
                    "Please check your internet connection and try again. If this problem persists," +
                    "please contact us at %s.", client.getApiBase(), Constants.EASYPOST_SUPPORT_EMAIL), e);
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    /**
     * Send an HTTP request to EasyPost.
     *
     * @param <T>      Any class.
     * @param method   The method of the API request.
     * @param endpoint The endpoint of the API request.
     * @param params   The params of the API request.
     * @param clazz    The class of the object for deserialization
     * @param client   The EasyPostClient object.
     * @return A clazz-type object.
     * @throws HttpError               when the HTTP connection cannot be made.
     * @throws EncodingError           when the request query cannot be encoded.
     * @throws JsonError               when the request body cannot be encoded or the
     *                                 response body cannot be parsed.
     * @throws RedirectError           when the request is redirected.
     * @throws UnauthorizedError       when the request is unauthorized.
     * @throws ForbiddenError          when the request is forbidden.
     * @throws PaymentError            when the request requires payment.
     * @throws NotFoundError           when the request endpoint is not found.
     * @throws MethodNotAllowedError   when the request method is not allowed.
     * @throws MissingParameterError   when the request client doesn't have API key.
     * @throws TimeoutError            when the request times out.
     * @throws BadRequestError         when the request is bad.
     * @throws InvalidRequestError     when the request is invalid.
     * @throws RateLimitError          when the request exceeds the rate limit.
     * @throws InternalServerError     when the request fails due to an internal
     *                                 server error.
     * @throws ServiceUnavailableError when the request fails due to a service
     *                                 unavailability.
     * @throws GatewayTimeoutError     when the request fails due to a gateway
     *                                 timeout.
     * @throws UnknownApiError         when the request fails due to an unknown API
     *                                 error.
     */
    public static <T> T request(final RequestMethod method, final String endpoint, final Map<String, Object> params,
            final Class<T> clazz, final EasyPostClient client)
            throws GatewayTimeoutError, RateLimitError, BadRequestError, InvalidRequestError, NotFoundError,
            TimeoutError, EncodingError,
            UnauthorizedError, MethodNotAllowedError, InternalServerError, UnknownApiError, ServiceUnavailableError,
            ForbiddenError, JsonError, HttpError, RedirectError, PaymentError, MissingParameterError {
        String apiVersion = client.getApiVersion();
        return request(method, endpoint, params, clazz, client, apiVersion);
    }

    /**
     * Send an HTTP request to EasyPost.
     *
     * @param <T>        Any class.
     * @param method     The method of the API request.
     * @param endpoint   The endpoint of the API request.
     * @param params     The params of the API request.
     * @param clazz      The class of the object for deserialization
     * @param client     The EasyPostClient object.
     * @param apiVersion The API version to use for this request.
     * @return A clazz-type object.
     * @throws HttpError               when the HTTP connection cannot be made.
     * @throws EncodingError           when the request query cannot be encoded.
     * @throws JsonError               when the request body cannot be encoded or the
     *                                 response body cannot be parsed.
     * @throws RedirectError           when the request is redirected.
     * @throws UnauthorizedError       when the request is unauthorized.
     * @throws ForbiddenError          when the request is forbidden.
     * @throws PaymentError            when the request requires payment.
     * @throws NotFoundError           when the request endpoint is not found.
     * @throws MethodNotAllowedError   when the request method is not allowed.
     * @throws MissingParameterError   when the request client doesn't have API key.
     * @throws TimeoutError            when the request times out.
     * @throws BadRequestError         when the request is bad.
     * @throws InvalidRequestError     when the request is invalid.
     * @throws RateLimitError          when the request exceeds the rate limit.
     * @throws InternalServerError     when the request fails due to an internal
     *                                 server error.
     * @throws ServiceUnavailableError when the request fails due to a service
     *                                 unavailability.
     * @throws GatewayTimeoutError     when the request fails due to a gateway
     *                                 timeout.
     * @throws UnknownApiError         when the request fails due to an unknown API
     *                                 error.
     */
    public static <T> T request(final RequestMethod method, final String endpoint, final Map<String, Object> params,
            final Class<T> clazz, final EasyPostClient client, final String apiVersion)
            throws EncodingError, JsonError, RedirectError, UnauthorizedError, ForbiddenError, PaymentError,
            NotFoundError, MethodNotAllowedError, TimeoutError, BadRequestError, InvalidRequestError, RateLimitError,
            InternalServerError, ServiceUnavailableError, GatewayTimeoutError, UnknownApiError, HttpError,
            MissingParameterError {
        String originalDNSCacheTTL = null;
        boolean allowedToSetTTL = true;
        String url = client.getApiBase() + "/" + apiVersion + "/" + endpoint;

        try {
            originalDNSCacheTTL = java.security.Security.getProperty(DNS_CACHE_TTL_PROPERTY_NAME);
            // disable DNS cache
            java.security.Security.setProperty(DNS_CACHE_TTL_PROPERTY_NAME, "0");
        } catch (SecurityException se) {
            allowedToSetTTL = false;
        }

        try {
            return httpRequest(method, url, params, clazz, client);
        } finally {
            if (allowedToSetTTL) {
                if (originalDNSCacheTTL == null) {
                    // value unspecified by implementation
                    java.security.Security.setProperty(DNS_CACHE_TTL_PROPERTY_NAME, "-1"); // cache forever
                } else {
                    java.security.Security.setProperty(DNS_CACHE_TTL_PROPERTY_NAME, originalDNSCacheTTL);
                }
            }
        }
    }

    /**
     * Send an HTTP request to EasyPost.
     *
     * @param <T>    Any class.
     * @param method The method of the API request.
     * @param url    The URL of the API request.
     * @param params The params of the API request.
     * @param clazz  The class of the object for deserialization
     * @param client The EasyPostClient object.
     * @return A clazz-type object.
     * @throws EncodingError           when the request query cannot be encoded.
     * @throws JsonError               when the request body cannot be encoded or the
     *                                 response body cannot be parsed.
     * @throws RedirectError           when the request is redirected.
     * @throws UnauthorizedError       when the request is unauthorized.
     * @throws ForbiddenError          when the request is forbidden.
     * @throws PaymentError            when the request requires payment.
     * @throws NotFoundError           when the request endpoint is not found.
     * @throws MethodNotAllowedError   when the request method is not allowed.
     * @throws MissingParameterError   when the request client doesn't have API key.
     * @throws TimeoutError            when the request times out.
     * @throws BadRequestError         when the request is bad.
     * @throws InvalidRequestError     when the request is invalid.
     * @throws RateLimitError          when the request exceeds the rate limit.
     * @throws InternalServerError     when the request fails due to an internal
     *                                 server error.
     * @throws ServiceUnavailableError when the request fails due to a service
     *                                 unavailability.
     * @throws GatewayTimeoutError     when the request fails due to a gateway
     *                                 timeout.
     * @throws UnknownApiError         when the request fails due to an unknown API
     *                                 error.
     */
    @SuppressWarnings("checkstyle:methodname")
    private static <T> T httpRequest(final RequestMethod method, final String url, final Map<String, Object> params,
            final Class<T> clazz, final EasyPostClient client)
            throws EncodingError, JsonError, RedirectError, UnauthorizedError, ForbiddenError, PaymentError,
            NotFoundError, MethodNotAllowedError, TimeoutError, BadRequestError, InvalidRequestError, RateLimitError,
            InternalServerError, ServiceUnavailableError, GatewayTimeoutError, UnknownApiError, HttpError,
            MissingParameterError {
        String query = null;
        JsonObject body = null;
        if (params != null) {
            switch (method) {
                case GET:
                case DELETE:
                    try {
                        query = createQuery(params);
                    } catch (UnsupportedEncodingException e) {
                        throw new EncodingError(
                                String.format("Unable to encode parameters to %s. Please email %s for assistance.",
                                        Constants.Http.CHARSET, Constants.EASYPOST_SUPPORT_EMAIL),
                                e);
                    }
                    break;
                case POST:
                case PUT:
                    try {
                        body = createBody(params);
                    } catch (Exception e) {
                        throw new JsonError(String.format(
                                "Unable to create JSON body from parameters. Please email %s for assistance.",
                                Constants.EASYPOST_SUPPORT_EMAIL), e);
                    }
                    break;
                default:
                    break;
            }
        }
        Instant requestTimestamp = Instant.now();
        UUID requestUuid = UUID.randomUUID();
        Map<String, String> headers = generateHookHeaders(client.getApiKey());

        RequestHookResponses requestResponse = new RequestHookResponses(headers, method.toString(), url, body,
                requestTimestamp.toString(), requestUuid.toString());

        client.getRequestHooks().executeEventHandler(requestResponse);

        EasyPostResponse response;
        try {
            // HTTPSURLConnection verifies SSL cert by default
            response = makeURLConnectionRequest(method, url, query, body, client);
        } catch (ClassCastException ce) {
            // appengine
            String appEngineEnv = System.getProperty("com.google.appengine.runtime.environment", null);
            if (appEngineEnv != null) {
                response = makeAppEngineRequest(method, url, query, body, client);
            } else {
                throw ce;
            }
        }
        int rCode = response.getResponseCode();
        String rBody = response.getResponseBody();

        ResponseHookResponses responseHookResponses = new ResponseHookResponses(rCode, headers, method.toString(), url,
                rBody, Instant.now().toString(), requestTimestamp.toString(), requestUuid.toString());
        client.getResponseHooks().executeEventHandler(responseHookResponses);

        if (rCode < HttpURLConnection.HTTP_OK || rCode >= HttpURLConnection.HTTP_MULT_CHOICE) {
            handleAPIError(rBody, rCode);
        }

        try {
            return Constants.Http.GSON.fromJson(rBody, clazz);
        } catch (JsonParseException e) {
            throw new JsonError(String.format("Unable to parse the API response. Please email %s for assistance.",
                    Constants.EASYPOST_SUPPORT_EMAIL), e);
        }
    }

    /**
     * Handles API error based on the error status code.
     *
     * @param rBody Body of the error message.
     * @param rCode Status code of the error message.
     * @throws RedirectError           when the request is redirected.
     * @throws UnauthorizedError       when the request is unauthorized.
     * @throws ForbiddenError          when the request is forbidden.
     * @throws PaymentError            when the request requires payment.
     * @throws NotFoundError           when the request endpoint is not found.
     * @throws MethodNotAllowedError   when the request method is not allowed.
     * @throws TimeoutError            when the request times out.
     * @throws BadRequestError         when the request is bad.
     * @throws InvalidRequestError     when the request is invalid.
     * @throws RateLimitError          when the request exceeds the rate limit.
     * @throws InternalServerError     when the request fails due to an internal
     *                                 server error.
     * @throws ServiceUnavailableError when the request fails due to a service
     *                                 unavailability.
     * @throws GatewayTimeoutError     when the request fails due to a gateway
     *                                 timeout.
     * @throws UnknownApiError         when the request fails due to an unknown API
     *                                 error.
     */
    protected static void handleAPIError(String rBody, final int rCode)
            throws RedirectError, UnauthorizedError, ForbiddenError, PaymentError, NotFoundError, MethodNotAllowedError,
            TimeoutError, BadRequestError, InvalidRequestError, RateLimitError, InternalServerError,
            ServiceUnavailableError,
            GatewayTimeoutError, UnknownApiError {
        if (rBody == null || rBody.length() == 0) {
            rBody = "{}";
        }
        APIException error;
        try {
            error = Constants.Http.GSON.fromJson(rBody, APIException.class);
        } catch (JsonParseException | UnsupportedOperationException e) {
            // Not an API error (eg: an HTML page from a proxy), the status code still determines what to throw
            error = null;
        }
        if (error == null) {
            error = new APIException(Constants.ErrorMessages.API_DID_NOT_RETURN_ERROR_DETAILS, "NO RESPONSE CODE",
                    null);
        }
        String errorMessage = error.getMessage();
        String errorCode = error.getCode();
        List<Object> errors = error.getErrors();

        if (rCode >= Constants.ErrorCodes.REDIRECT_CODE_BEGIN && rCode <= Constants.ErrorCodes.REDIRECT_CODE_END) {
            throw new RedirectError(errorMessage, errorCode, errors, rCode);
        }

        switch (rCode) {
            case Constants.ErrorCodes.UNAUTHORIZED_ERROR:
                throw new UnauthorizedError(errorMessage, errorCode, errors, rCode);
            case Constants.ErrorCodes.FORBIDDEN_ERROR:
                throw new ForbiddenError(errorMessage, errorCode, errors, rCode);
            case Constants.ErrorCodes.PAYMENT_ERROR:
                throw new PaymentError(errorMessage, errorCode, errors, rCode);
            case Constants.ErrorCodes.NOT_FOUND_ERROR:
                throw new NotFoundError(errorMessage, errorCode, errors, rCode);
            case Constants.ErrorCodes.METHOD_NOT_ALLOWED_ERROR:
                throw new MethodNotAllowedError(errorMessage, errorCode, errors, rCode);
            case Constants.ErrorCodes.TIMEOUT_ERROR:
                throw new TimeoutError(errorMessage, errorCode, errors, rCode);
            case Constants.ErrorCodes.BAD_REQUEST_ERROR:
                throw new BadRequestError(errorMessage, errorCode, errors, rCode);
            case Constants.ErrorCodes.INVALID_REQUEST_ERROR:
                throw new InvalidRequestError(errorMessage, errorCode, errors, rCode);
            case Constants.ErrorCodes.RATE_LIMIT_ERROR:
                throw new RateLimitError(errorMessage, errorCode, errors, rCode);
            case Constants.ErrorCodes.INTERNAL_SERVER_ERROR:
                throw new InternalServerError(errorMessage, errorCode, errors, rCode);
            case Constants.ErrorCodes.SERVICE_UNAVAILABLE_ERROR:
                throw new ServiceUnavailableError(errorMessage, errorCode, errors, rCode);
            case Constants.ErrorCodes.GATEWAY_TIMEOUT_ERROR:
                throw new GatewayTimeoutError(errorMessage, errorCode, errors, rCode);
            default:
                throw new UnknownApiError(errorMessage, errorCode, errors, rCode);
        }
    }

    /**
     * Make a request using Google's App Engine library.
     *
     * @param method The HTTP method.
     * @param url    The URL to make the request to.
     * @param query  The query string.
     * @param body   The request body.
     * @param client The EasyPost client.
     * @return The response from the API.
     * @throws HttpError when the request process fails.
     */
    @Generated // Exclude from the jacoco test coverage
    private static EasyPostResponse makeAppEngineRequest(final RequestMethod method, String url, final String query,
            final JsonObject body, final EasyPostClient client)
            throws HttpError {
        String unknownErrorMessage = String.format(
                "Sorry, an unknown error occurred while trying to use the Google App Engine runtime." +
                        "Please email %s for assistance.",
                Constants.EASYPOST_SUPPORT_EMAIL);
        try {
            if ((method == RequestMethod.GET || method == RequestMethod.DELETE) && query != null) {
                url = String.format("%s?%s", url, query);
            }
            URL fetchURL = new URL(url);

            Class<?> requestMethodClass = Class.forName("com.google.appengine.api.urlfetch.HTTPMethod");
            Object httpMethod = requestMethodClass.getDeclaredField(method.name()).get(null);

            Class<?> fetchOptionsBuilderClass = Class.forName("com.google.appengine.api.urlfetch.FetchOptions$Builder");
            Object fetchOptions = null;
            try {
                fetchOptions = fetchOptionsBuilderClass.getDeclaredMethod("validateCertificate").invoke(null);
            } catch (NoSuchMethodException e) {
                System.err.printf(
                        "Warning: this App Engine SDK version does not allow verification of SSL certificates;" +
                                "this exposes you to a MITM attack. Please upgrade your App Engine SDK to >=1.5.0. " +
                                "If you have questions, email %s.%n",
                        Constants.EASYPOST_SUPPORT_EMAIL);
                fetchOptions = fetchOptionsBuilderClass.getDeclaredMethod("withDefaults").invoke(null);
            }

            Class<?> fetchOptionsClass = Class.forName("com.google.appengine.api.urlfetch.FetchOptions");

            // Heroku times out after 30s, so leave some time for the API to return a
            // response
            fetchOptionsClass.getDeclaredMethod("setDeadline", java.lang.Double.class)
                    .invoke(fetchOptions, client.getConnectionTimeoutMilliseconds());

            Class<?> requestClass = Class.forName("com.google.appengine.api.urlfetch.HTTPRequest");

            Object request = requestClass.getDeclaredConstructor(URL.class, requestMethodClass, fetchOptionsClass)
                    .newInstance(fetchURL, httpMethod, fetchOptions);

            if ((method == RequestMethod.POST || method == RequestMethod.PUT) && body != null) {
                String bodyString = body.toString();
                requestClass.getDeclaredMethod("setPayload", byte[].class)
                    .invoke(request, bodyString.getBytes(Charset.defaultCharset()));
            }

            for (Map.Entry<String, String> header : generateHeaders(client.getApiKey()).entrySet()) {
                Class<?> httpHeaderClass = Class.forName("com.google.appengine.api.urlfetch.HTTPHeader");
                Object reqHeader = httpHeaderClass.getDeclaredConstructor(String.class, String.class)
                        .newInstance(header.getKey(), header.getValue());
                requestClass.getDeclaredMethod("setHeader", httpHeaderClass).invoke(request, reqHeader);
            }

            Class<?> urlFetchFactoryClass = Class.forName("com.google.appengine.api.urlfetch.URLFetchServiceFactory");
            Object urlFetchService = urlFetchFactoryClass.getDeclaredMethod("getURLFetchService").invoke(null);

            Method fetchMethod = urlFetchService.getClass().getDeclaredMethod("fetch", requestClass);
            fetchMethod.setAccessible(true);
            Object response = fetchMethod.invoke(urlFetchService, request);

            int responseCode = (Integer) response.getClass().getDeclaredMethod("getResponseCode").invoke(response);
            byte[] responseContent = (byte[]) response.getClass().getDeclaredMethod("getContent").invoke(response);
            if (responseContent != null && responseContent.length > Constants.Http.MAX_RESPONSE_BODY_BYTES) {
                throw responseBodyTooLargeError();
            }
            String responseBody = new String(responseContent, Constants.Http.CHARSET);

            return new EasyPostResponse(responseCode, responseBody);

        } catch (InvocationTargetException | MalformedURLException | SecurityException | NoSuchFieldException
                | NoSuchMethodException | ClassNotFoundException | IllegalArgumentException | IllegalAccessException
                | InstantiationException | MissingParameterError | UnsupportedEncodingException e) {
            throw new HttpError(unknownErrorMessage, e);
        }
    }
}

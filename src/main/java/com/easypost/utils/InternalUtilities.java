package com.easypost.utils;

import com.easypost.Constants;
import com.easypost.exception.API.EncodingError;
import com.easypost.exception.General.InvalidParameterError;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;

import java.util.Map;

public abstract class InternalUtilities {
    /**
     * Create Encoded URL from a Map.
     *
     * @param params    Map of parameters to be encoded.
     * @param parentKey Parent key in the encoded URL.
     * @return Encoded URL for Stripe API call.
     * @throws EncodingError when the URL encoding fails.
     */
    public static String getEncodedURL(Map<String, String> params, String parentKey) throws EncodingError {
        StringBuilder result = new StringBuilder();
        boolean first = true;

        try {
            for (Map.Entry<String, String> entry : params.entrySet()) {
                if (first) {
                    first = false;
                } else {
                    result.append("&");
                }

                result.append(URLEncoder.encode(parentKey + "[" + entry.getKey() + "]", "UTF-8"));
                result.append("=");
                result.append(URLEncoder.encode(entry.getValue(), "UTF-8"));
            }
        } catch (Exception e) {
            throw new EncodingError("Something went wrong during the URL encoding.");
        }

        return result.toString();
    }

    /**
     * Extract a value from a Map, or return a default value if the key is not present.
     * @param map Map to extract from
     * @param key Key to extract
     * @param defaultValue Default value to return if the key is not present
     * @return Value from the map, or the default value if the key is not present
     * @param <TElement> Type of the value to extract
     */
    @SuppressWarnings("unchecked")
    public static <TElement> TElement getOrDefault(Map<String, Object> map, String key, TElement defaultValue) {
        // The built-in Map<String, Object>.getOrDefault() method extracts a value of type Object,
        // so this handles the cast.
        return (TElement) map.getOrDefault(key, defaultValue);
    }

    /**
     * Encode a caller-supplied value (usually an object ID) so it stays a single URL path segment.
     * URLEncoder does form encoding, so its output is adjusted to RFC 3986 percent-encoding. It leaves "." alone, so
     * the dot segments "." and ".." (and null and the empty string) are rejected outright. Without this, an ID such as
     * "../api_keys/ak_123" would be sent as is and could be resolved to a different API path.
     *
     * @param value The path parameter, usually an object ID.
     * @return The encoded segment.
     * @throws InvalidParameterError if the value is null, empty, "." or "..".
     */
    public static String encodePathSegment(final String value) throws InvalidParameterError {
        if (value == null || isEmptyOrDotSegment(value)) {
            throw new InvalidParameterError("path parameter \"" + value + "\"");
        }

        try {
            return URLEncoder.encode(value, Constants.Http.CHARSET).replace("+", "%20").replace("*", "%2A")
                    .replace("%7E", "~");
        } catch (UnsupportedEncodingException e) {
            throw new InvalidParameterError("path parameter \"" + value + "\"");
        }
    }

    /**
     * Reject a request path with an empty, "." or ".." segment. Literal paths in this library never contain one, so
     * such a segment can only come from an unencoded path parameter, and could otherwise be resolved into a different
     * API resource. "%2e" and "\\" are treated as "." and "/", as some HTTP stacks do. The query string is
     * not checked.
     *
     * @param path The request path, relative to the API version.
     * @throws InvalidParameterError if the path has an empty, "." or ".." segment.
     */
    public static void checkPathSegments(final String path) throws InvalidParameterError {
        String segments = path.split("[?#]", 2)[0].replaceAll("(?i)%2e", ".").replace('\\', '/');
        if (segments.startsWith("/")) {
            segments = segments.substring(1);
        }

        for (String segment : segments.split("/", -1)) {
            if (isEmptyOrDotSegment(segment)) {
                throw new InvalidParameterError("path \"" + path + "\"");
            }
        }
    }

    /**
     * Check if a path segment is empty, "." or "..".
     *
     * @param segment The path segment to check.
     * @return true if the segment is empty, "." or "..".
     */
    private static boolean isEmptyOrDotSegment(final String segment) {
        return segment.isEmpty() || segment.equals(".") || segment.equals("..");
    }
}

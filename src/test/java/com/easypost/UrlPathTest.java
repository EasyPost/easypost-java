package com.easypost;

import com.easypost.exception.EasyPostException;
import com.easypost.exception.General.InvalidParameterError;
import com.easypost.http.Requestor.RequestMethod;
import com.easypost.model.PaymentMethod;
import com.easypost.service.EasyPostClient;
import com.easypost.utils.InternalUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import javax.net.ssl.HttpsURLConnection;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

public final class UrlPathTest {
    private static final String TRAVERSAL_ID = "../api_keys/ak_123";

    private final List<String> requests = new ArrayList<>();
    private String responseBody;
    private EasyPostClient client;

    /**
     * Record each request path instead of sending the request. The URL is parsed with java.net.URL, as the real
     * connection does, so tests see the path that would go on the wire.
     *
     * @throws EasyPostException when the client cannot be created.
     */
    @BeforeEach
    public void setUp() throws EasyPostException {
        responseBody = "{\"object\": \"Webhook\", \"id\": \"hook_123\"}";
        client = new EasyPostClient("EZTK_dummy");
        EasyPost._vcrUrlFunction = url -> {
            try {
                requests.add(new URL(url).getPath());
                return mockConnection();
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        };
    }

    /**
     * Clear the connection override after each test.
     */
    @AfterEach
    public void tearDown() {
        EasyPost._vcrUrlFunction = null;
    }

    /**
     * Build a mocked connection that returns a 200 response with the current response body.
     *
     * @return HttpsURLConnection object.
     * @throws IOException if the mock cannot be set up.
     */
    private HttpsURLConnection mockConnection() throws IOException {
        byte[] body = responseBody.getBytes(StandardCharsets.UTF_8);
        HttpsURLConnection connection = Mockito.mock(HttpsURLConnection.class);
        Mockito.when(connection.getResponseCode()).thenReturn(200);
        Mockito.when(connection.getContentLengthLong()).thenReturn((long) body.length);
        Mockito.when(connection.getInputStream()).thenReturn(new ByteArrayInputStream(body));
        Mockito.when(connection.getOutputStream()).thenReturn(new ByteArrayOutputStream());
        return connection;
    }

    /**
     * Test that every value is encoded as a single segment, with RFC 3986 percent-encoding.
     *
     * @throws EasyPostException when the value cannot be encoded.
     */
    @Test
    public void testEncodePathSegment() throws EasyPostException {
        assertEquals("shp_123", InternalUtilities.encodePathSegment("shp_123"));
        assertEquals("..%2Fapi_keys", InternalUtilities.encodePathSegment("../api_keys"));
        assertEquals("a%3Fb%23c%5Cd%252e", InternalUtilities.encodePathSegment("a?b#c\\d%2e"));
        assertEquals("a%20b%2Bc%2A~", InternalUtilities.encodePathSegment("a b+c*~"));
    }

    /**
     * Test that null, empty and dot-segment values are rejected before any request.
     */
    @Test
    public void testDotSegmentIdsAreRejectedBeforeAnyRequest() {
        for (String value : Arrays.asList(null, "", ".", "..")) {
            assertThrows(InvalidParameterError.class, () -> InternalUtilities.encodePathSegment(value));
            assertThrows(InvalidParameterError.class, () -> client.webhook.delete(value));
        }

        assertEquals(Collections.emptyList(), requests);
    }

    /**
     * Test that a traversal ID stays inside the intended collection.
     *
     * @throws EasyPostException when the request fails.
     */
    @Test
    public void testIdsCannotChangeTheRequestPath() throws EasyPostException {
        client.webhook.delete(TRAVERSAL_ID);
        client.webhook.retrieve("%2e%2e/api_keys/ak_123");
        client.webhook.retrieve("wh_1?x=1#frag");
        client.claim.cancel(TRAVERSAL_ID);
        client.event.retrievePayload("evt_1", "../../api_keys");

        assertEquals(Arrays.asList("/v2/webhooks/..%2Fapi_keys%2Fak_123",
                "/v2/webhooks/%252e%252e%2Fapi_keys%2Fak_123", "/v2/webhooks/wh_1%3Fx%3D1%23frag",
                "/v2/claims/..%2Fapi_keys%2Fak_123/cancel", "/v2/events/evt_1/payloads/..%2F..%2Fapi_keys"), requests);
    }

    /**
     * Test that a traversal report type or ID stays inside the reports collection.
     *
     * @throws EasyPostException when the request fails.
     */
    @Test
    public void testReportTypeAndIdCannotChangeTheRequestPath() throws EasyPostException {
        Map<String, Object> createParams = new HashMap<>();
        createParams.put("type", "../api_keys");
        Map<String, Object> allParams = new HashMap<>();
        allParams.put("type", "%2e%2e/api_keys");

        client.report.create(createParams);
        client.report.all(allParams);
        client.report.retrieve(TRAVERSAL_ID);

        assertEquals(Arrays.asList("/v2/reports/..%2Fapi_keys", "/v2/reports/%252e%252e%2Fapi_keys",
                "/v2/reports/..%2Fapi_keys%2Fak_123"), requests);
    }

    /**
     * Test that a traversal FedEx account number stays inside the registrations collection.
     *
     * @throws EasyPostException when the request fails.
     */
    @Test
    public void testFedExAccountNumberCannotChangeTheRequestPath() throws EasyPostException {
        client.fedexRegistration.registerAddress(TRAVERSAL_ID, new HashMap<>());
        client.fedexRegistration.requestPin(TRAVERSAL_ID, "SMS", new HashMap<>());
        client.fedexRegistration.validatePin(TRAVERSAL_ID, new HashMap<>());
        client.fedexRegistration.submitInvoice(TRAVERSAL_ID, new HashMap<>());

        String base = "/v2/fedex_registrations/..%2Fapi_keys%2Fak_123";
        assertEquals(Arrays.asList(base + "/address", base + "/pin", base + "/pin/validate", base + "/invoice"),
                requests);
    }

    /**
     * Test that a traversal payment method ID stays inside its collection.
     *
     * @throws EasyPostException when the request fails.
     */
    @Test
    public void testPaymentMethodIdCannotChangeTheRequestPath() throws EasyPostException {
        responseBody = "{\"id\": \"cust_123\", \"primary_payment_method\": "
                + "{\"id\": \"../api_keys/ak_123\", \"object\": \"CreditCard\"}}";

        client.billing.fundWallet("100", PaymentMethod.Priority.PRIMARY);
        client.billing.deletePaymentMethod(PaymentMethod.Priority.PRIMARY);

        assertEquals(Arrays.asList("/v2/payment_methods", "/v2/credit_cards/..%2Fapi_keys%2Fak_123/charges",
                "/v2/payment_methods", "/v2/credit_cards/..%2Fapi_keys%2Fak_123"), requests);
    }

    /**
     * Test that an unencoded empty or dot segment is rejected before any request.
     */
    @Test
    public void testUnencodedDotSegmentsAreRejectedBeforeAnyRequest() {
        for (String path : Arrays.asList("webhooks/../api_keys", "/webhooks/./x", "webhooks/%2e%2E/x",
                "webhooks/.%2e/x", "webhooks\\..\\x", "webhooks//x", "webhooks/")) {
            assertThrows(InvalidParameterError.class,
                    () -> client.makeApiCall(RequestMethod.GET, path, new HashMap<>()));
        }

        assertEquals(Collections.emptyList(), requests);
        assertDoesNotThrow(() -> InternalUtilities.checkPathSegments("/shipments/shp_123/buy?next=/../x"));
    }
}

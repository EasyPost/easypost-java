package com.easypost.service;

import com.easypost.exception.EasyPostException;
import com.easypost.exception.General.EndOfPaginationError;
import com.easypost.http.Requestor;
import com.easypost.http.Requestor.RequestMethod;
import com.easypost.model.EventCollection;
import com.easypost.model.Event;
import com.easypost.model.Payload;
import com.easypost.model.PayloadCollection;
import com.easypost.utils.InternalUtilities;
import lombok.SneakyThrows;

import java.util.List;
import java.util.Map;
import java.util.function.Function;

public class EventService {
    private final EasyPostClient client;

    /**
     * EventService constructor.
     *
     * @param client The client object.
     */
    EventService(EasyPostClient client) {
        this.client = client;
    }

    /**
     * Retrieve a Event from the API.
     *
     * @param id ID of the Event to retrieve
     * @return Event object
     * @throws EasyPostException when the request fails.
     */
    public Event retrieve(final String id) throws EasyPostException {
        String endpoint = "events/" + InternalUtilities.encodePathSegment(id);

        return Requestor.request(RequestMethod.GET, endpoint, null, Event.class, client);
    }

    /**
     * Get a list of Events.
     *
     * @param params A map of parameters to pass to the API.
     * @return EventCollection object
     * @throws EasyPostException when the request fails.
     */
    public EventCollection all(final Map<String, Object> params) throws EasyPostException {
        String endpoint = "events";

        EventCollection collection =
                Requestor.request(RequestMethod.GET, endpoint, params, EventCollection.class, client);
        collection.setStartDatetime(InternalUtilities.getOrDefault(params, "start_datetime", null));
        collection.setEndDatetime(InternalUtilities.getOrDefault(params, "end_datetime", null));

        return collection;
    }

    /**
     * Get the next page of an EventCollection.
     *
     * @param collection EventCollection to get next page of.
     * @return EventCollection object.
     * @throws EndOfPaginationError when there are no more pages to retrieve.
     */
    public EventCollection getNextPage(EventCollection collection) throws EndOfPaginationError {
        return getNextPage(collection, null);
    }

    /**
     * Get the next page of an EventCollection.
     *
     * @param collection EventCollection to get next page of.
     * @param pageSize   The number of results to return on the next page.
     * @return EventCollection object.
     * @throws EndOfPaginationError when there are no more pages to retrieve.
     */
    public EventCollection getNextPage(EventCollection collection, Integer pageSize) throws EndOfPaginationError {
        return collection.getNextPage(new Function<Map<String, Object>, EventCollection>() {
            @Override @SneakyThrows
            public EventCollection apply(Map<String, Object> parameters) {
                return all(parameters);
            }
        }, collection.getEvents(), pageSize);
    }

    /**
     * Retrieve all payloads.
     *
     * @param eventId The ID of event.
     * @return List of Payload objects.
     * @throws EasyPostException when the request fails.
     */
    public List<Payload> retrieveAllPayloads(final String eventId) throws EasyPostException {
        String endpoint = "events/" + InternalUtilities.encodePathSegment(eventId) + "/payloads";

        PayloadCollection payloads =
                Requestor.request(RequestMethod.GET, endpoint, null, PayloadCollection.class,
                        client);

        return payloads.getPayloads();
    }

    /**
     * Retrieve a payload.
     *
     * @param eventId   The ID of event.
     * @param payloadId The ID of payload.
     * @return PayloadCollection object
     * @throws EasyPostException when the request fails.
     */
    public Payload retrievePayload(final String eventId, final String payloadId) throws EasyPostException {
        String endpoint = "events/" + InternalUtilities.encodePathSegment(eventId)
                + "/payloads/" + InternalUtilities.encodePathSegment(payloadId);

        return Requestor.request(RequestMethod.GET, endpoint, null, Payload.class,
                client);
    }
}

package com.easypost.service;

import com.easypost.exception.EasyPostException;
import com.easypost.exception.General.EndOfPaginationError;
import com.easypost.http.Requestor;
import com.easypost.http.Requestor.RequestMethod;
import com.easypost.model.InsuranceCollection;
import com.easypost.model.Insurance;
import com.easypost.utils.InternalUtilities;
import lombok.SneakyThrows;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

public class InsuranceService {
    private final EasyPostClient client;

    /**
     * InsuranceService constructor.
     *
     * @param client The client object.
     */
    InsuranceService(EasyPostClient client) {
        this.client = client;
    }

    /**
     * Create a new Insurance object from a map of parameters.
     *
     * @param params Map of parameters.
     * @return Insurance object
     * @throws EasyPostException when the request fails.
     */
    public Insurance create(final Map<String, Object> params) throws EasyPostException {
        Map<String, Object> wrappedParams = new HashMap<String, Object>();
        wrappedParams.put("insurance", params);

        String endpoint = "insurances";

        return Requestor.request(RequestMethod.POST, endpoint, wrappedParams, Insurance.class, client);
    }

    /**
     * Retrieve an Insurance from the API.
     *
     * @param id The ID of the Insurance to retrieve.
     * @return Insurance object
     * @throws EasyPostException when the request fails.
     */
    public Insurance retrieve(final String id) throws EasyPostException {
        String endpoint = "insurances/" + InternalUtilities.encodePathSegment(id);

        return Requestor.request(RequestMethod.GET, endpoint, null, Insurance.class, client);
    }

    /**
     * Get a list of Insurances.
     *
     * @param params a map of parameters
     * @return InsuranceCollection object
     * @throws EasyPostException when the request fails.
     */
    public InsuranceCollection all(final Map<String, Object> params) throws EasyPostException {
        String endpoint = "insurances";

        InsuranceCollection collection =
                Requestor.request(RequestMethod.GET, endpoint, params, InsuranceCollection.class, client);
        collection.setStartDatetime(InternalUtilities.getOrDefault(params, "start_datetime", null));
        collection.setEndDatetime(InternalUtilities.getOrDefault(params, "end_datetime", null));

        return collection;
    }

    /**
     * Refund an Insurance from the API.
     *
     * @param id The ID of the Insurance to refund.
     * @return Insurance object
     * @throws EasyPostException when the request fails.
     */
    public Insurance refund(final String id) throws EasyPostException {
        String endpoint = String.format("insurances/%s/refund", InternalUtilities.encodePathSegment(id));
        
        return Requestor.request(RequestMethod.POST, endpoint, null, Insurance.class, client);
    }

    /**
     * Get the next page of an InsuranceCollection.
     *
     * @param collection InsuranceCollection to get next page of.
     * @return InsuranceCollection object.
     * @throws EndOfPaginationError when there are no more pages to retrieve.
     */
    public InsuranceCollection getNextPage(InsuranceCollection collection) throws EndOfPaginationError {
        return getNextPage(collection, null);
    }

    /**
     * Get the next page of an InsuranceCollection.
     *
     * @param collection InsuranceCollection to get next page of.
     * @param pageSize   The number of results to return on the next page.
     * @return InsuranceCollection object.
     * @throws EndOfPaginationError when there are no more pages to retrieve.
     */
    public InsuranceCollection getNextPage(
            InsuranceCollection collection, Integer pageSize) throws EndOfPaginationError {
        return collection.getNextPage(new Function<Map<String, Object>, InsuranceCollection>() {
            @Override @SneakyThrows
            public InsuranceCollection apply(Map<String, Object> parameters) {
                return all(parameters);
            }
        }, collection.getInsurances(), pageSize);
    }
}

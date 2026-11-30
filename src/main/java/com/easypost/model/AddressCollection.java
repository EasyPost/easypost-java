package com.easypost.model;

import java.util.List;
import java.util.Map;

import lombok.Getter;
import lombok.Setter;

@Getter
public final class AddressCollection extends PaginatedCollection<Address> {
    private List<Address> addresses;

    @Setter
    private String startDatetime;

    @Setter
    private String endDatetime;

    @Override
    protected Map<String, Object> buildNextPageParameters(List<Address> addresses, Integer pageSize) {
        String lastId = addresses.get(addresses.size() - 1).getId();

        Map<String, Object> parameters = new java.util.HashMap<>();
        parameters.put("before_id", lastId);

        if (pageSize != null) {
            parameters.put("page_size", pageSize);
        }

        if (startDatetime != null) {
            parameters.put("start_datetime", startDatetime);
        }
        if (endDatetime != null) {
            parameters.put("end_datetime", endDatetime);
        }

        return parameters;
    }
}

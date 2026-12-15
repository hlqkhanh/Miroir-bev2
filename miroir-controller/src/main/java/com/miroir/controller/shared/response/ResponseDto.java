package com.miroir.controller.shared.response;

import com.fasterxml.jackson.annotation.JsonFilter;

import java.util.Set;

/** Preserve optional output fields without adding wrappers to individual DTO properties. */
@JsonFilter("responseFields")
public abstract class ResponseDto {
    private Set<String> presentFields = Set.of();

    public final void fieldsPresent(Set<String> fields) {
        presentFields = Set.copyOf(fields);
    }

    public final boolean includes(String field) {
        return presentFields.contains(field);
    }

    public final void includeFields(String... fields) {
        var combined = new java.util.HashSet<>(presentFields);
        combined.addAll(java.util.List.of(fields));
        presentFields = Set.copyOf(combined);
    }
}

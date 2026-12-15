package com.miroir.application.identity.model;

import static com.miroir.domain.shared.Values.str;

import com.miroir.application.identity.command.*;
import com.miroir.domain.shared.Change;

public record ShopAttributes(
        Change<String> description,
        Change<String> logoUrl,
        Change<String> coverUrl,
        Change<ContactInput> contact) {
    private static Change<String> text(String value, boolean create) {
        return create || value != null ? Change.set(str(value).trim()) : Change.unchanged();
    }

    public static ShopAttributes normalize(ShopEditCommand input, boolean create) {
        return new ShopAttributes(
                text(input.description(), create),
                text(input.logoUrl(), create),
                text(input.coverUrl(), create),
                create || input.contact() != null
                        ? Change.set(
                                input.contact() == null ? ContactInput.empty() : input.contact())
                        : Change.unchanged());
    }
}

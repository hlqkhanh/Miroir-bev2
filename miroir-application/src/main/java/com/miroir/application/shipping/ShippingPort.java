package com.miroir.application.shipping;

import com.miroir.application.commerce.command.CheckoutCommand;
import com.miroir.application.shipping.command.AddressEditCommand;
import com.miroir.application.shipping.model.*;

import java.util.List;

public interface ShippingPort {
    List<ShippingRate> rates(String shopId, long value, AddressEditCommand recipient, long weight);

    ShippingQuote checkout(
            String shopId,
            long value,
            RecipientSnapshot recipient,
            CheckoutCommand.ShippingSelection selected);
}

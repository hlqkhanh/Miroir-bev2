package com.miroir.application.commerce.command;

import com.miroir.application.shipping.command.AddressEditCommand;

import java.util.*;

/** Typed application input; null means no supplied value. */
public record ShippingRatesCommand(
        String shopId, AddressEditCommand deliveryAddress, Double itemsValue, Double itemsWeight) {}

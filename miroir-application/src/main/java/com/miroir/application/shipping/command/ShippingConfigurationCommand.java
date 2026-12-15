package com.miroir.application.shipping.command;

import java.util.*;

/** Typed application input; null means no supplied value. */
public record ShippingConfigurationCommand(
        Boolean is_active,
        String environment,
        String shop_code,
        PickupAddressInput pickup_address,
        CredentialsInput credentials) {}

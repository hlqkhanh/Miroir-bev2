package com.miroir.controller.identity.response;

import com.miroir.controller.billing.response.SubscriptionResponse;
import com.miroir.controller.shared.response.ResponseDto;

import java.util.List;

public final class AccountResponse extends ResponseDto {
    public String createdAt;
    public String email;
    public List<String> favoriteProductIds;
    public String id;
    public String name;
    public AccountProfileResponse profile;
    public Boolean profileCompleted;
    public Boolean profileSkipped;
    public String status;
    public SubscriptionResponse subscription;
    public String updatedAt;
    public AccountWelcomeOfferResponse welcomeOffer;
    public String phone;
    public String role;
    public String shopId;
    public String approvedAt;
}

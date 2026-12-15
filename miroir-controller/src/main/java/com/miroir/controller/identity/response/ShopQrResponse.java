package com.miroir.controller.identity.response;

public record ShopQrResponse(ShopResponse shop, String qrImageUrl, String qrImagePublicId) {}

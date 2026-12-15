package com.miroir.application.media;

public record EvidenceImage(String imageUrl, String publicId) {
    public static EvidenceImage from(UploadedMedia upload) {
        return new EvidenceImage(upload.url(), upload.publicId());
    }
}

package com.miroir.application.media;

/**
 * Provider-independent upload result. Numeric metadata retains its existing JSON/BSON
 * representation.
 */
public record UploadedMedia(
        String url,
        String publicId,
        Number width,
        Number height,
        Number bytes,
        boolean bytesDefined) {
    public Number bytesOrDefault(int fallback) {
        if (bytesDefined) return bytes;
        return fallback;
    }
}

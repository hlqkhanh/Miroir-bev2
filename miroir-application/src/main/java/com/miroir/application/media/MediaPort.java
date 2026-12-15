package com.miroir.application.media;

import com.miroir.application.shared.UseCaseRequest.Upload;

public interface MediaPort {
    UploadedMedia upload(Upload file);

    void delete(String publicId);
}

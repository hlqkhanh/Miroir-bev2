package com.miroir.controller.shared;

import com.miroir.application.shared.*;

import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

public final class HttpUploads {
    private HttpUploads() {}

    public static UseCaseRequest.Upload file(MultipartFile f) {
        if (f == null || f.isEmpty()) return null;
        try {
            return new UseCaseRequest.Upload(
                    f.getName(),
                    f.getOriginalFilename() == null ? "upload" : f.getOriginalFilename(),
                    f.getContentType(),
                    f.getBytes());
        } catch (IOException e) {
            throw new ApiFailure(400, "Could not read uploaded file.");
        }
    }
}

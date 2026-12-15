package com.miroir.infrastructure.media;

import static com.miroir.domain.shared.Values.*;

import com.cloudinary.Cloudinary;
import com.miroir.application.media.MediaPort;
import com.miroir.application.media.UploadedMedia;
import com.miroir.application.shared.*;

import java.util.*;

public final class CloudinaryAdapter implements MediaPort {
    private final Cloudinary cloudinary;
    private final String folder, testImage;

    public CloudinaryAdapter(Map<String, Object> config, String folder, String testImage) {
        this.cloudinary = new Cloudinary(config);
        this.folder = folder;
        this.testImage = testImage;
    }

    @SuppressWarnings("unchecked")
    public UploadedMedia upload(UseCaseRequest.Upload file) {
        if (file == null) throw new ApiFailure(400, "Image file is required.");
        if (file.bytes().length > 10 * 1024 * 1024)
            throw new ApiFailure(400, "Uploaded file is too large.");
        if (file.contentType() == null || !file.contentType().startsWith("image/"))
            throw new ApiFailure(400, "Only image files are allowed.");
        if (testImage != null)
            return new UploadedMedia(testImage, "e2e-" + id(), null, null, null, false);
        try {
            Map<String, Object> response =
                    cloudinary
                            .uploader()
                            .upload(
                                    file.bytes(),
                                    m(
                                            "folder",
                                            folder,
                                            "resource_type",
                                            "image",
                                            "use_filename",
                                            true,
                                            "unique_filename",
                                            true,
                                            "filename_override",
                                            file.filename().replaceFirst("\\.[^.]+$", "")));
            return new UploadedMedia(
                    response.get("secure_url") == null ? null : str(response.get("secure_url")),
                    response.get("public_id") == null ? null : str(response.get("public_id")),
                    response.get("width") instanceof Number width ? width : null,
                    response.get("height") instanceof Number height ? height : null,
                    response.get("bytes") instanceof Number bytes ? bytes : null,
                    response.containsKey("bytes"));
        } catch (Exception e) {
            throw new ApiFailure(502, "Failed to upload image to Cloudinary.");
        }
    }

    public void delete(String publicId) {
        if (publicId == null || publicId.isBlank() || testImage != null) return;
        try {
            cloudinary.uploader().destroy(publicId, m("resource_type", "image"));
        } catch (Exception e) {
            throw new ApiFailure(502, "Failed to delete image from Cloudinary.");
        }
    }
}

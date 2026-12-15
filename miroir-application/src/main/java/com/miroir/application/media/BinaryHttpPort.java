package com.miroir.application.media;

import com.miroir.application.shared.UseCaseRequest.Upload;
import java.util.Map;

public interface BinaryHttpPort {
    Upload download(String url, String filename, int timeoutSeconds);

    Map<String, Object> multipart(
            String url,
            Map<String, String> headers,
            Map<String, String> fields,
            String fileField,
            Upload file,
            int timeoutSeconds);
}

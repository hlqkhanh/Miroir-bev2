package com.miroir.controller.conversation.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class ChatImageResponse extends ResponseDto {
    public String url;
    public String imageUrl;
    public String publicId;
    public Number width;
    public Number height;
    public Number bytes;
    public String mimeType;
}

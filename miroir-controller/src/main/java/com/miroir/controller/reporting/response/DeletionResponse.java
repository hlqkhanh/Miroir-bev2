package com.miroir.controller.reporting.response;

import com.miroir.controller.shared.response.ResponseDto;

import java.util.List;

public final class DeletionResponse extends ResponseDto {

    public Number deletedCount;

    public List<DeletedUserResponse> deletedUsers;

    public Number remainingTotal;
}

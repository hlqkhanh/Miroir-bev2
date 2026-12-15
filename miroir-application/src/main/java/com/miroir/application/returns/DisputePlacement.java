package com.miroir.application.returns;

import com.miroir.domain.returns.model.Dispute;

import java.util.List;

/** Order and evidence snapshots captured when a case is opened. */
public record DisputePlacement(
        String orderCode, String returnId, List<Dispute.Attachment> attachments) {
    public DisputePlacement {
        attachments = List.copyOf(attachments);
    }
}

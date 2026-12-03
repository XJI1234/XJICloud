package com.xjicloud.job.dto;

import java.util.List;
import java.util.UUID;

public record CreateDatasetResponse(
        UUID datasetId,
        String manifestUploadUrl,
        List<PresignedUploadItem> uploads
) {
}

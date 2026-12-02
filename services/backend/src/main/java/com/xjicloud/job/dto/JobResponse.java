package com.xjicloud.job.dto;

import com.xjicloud.job.JobStatus;
import com.xjicloud.job.TrainingProvider;
import java.time.Instant;
import java.util.UUID;

public record JobResponse(
        UUID id,
        UUID projectId,
        UUID datasetId,
        String datasetName,
        String name,
        String executionId,
        TrainingProvider provider,
        JobStatus status,
        int progress,
        String stage,
        String message,
        String downloadUrl,
        String errorMessage,
        Instant createdAt,
        Instant updatedAt,
        String computeStatus,
        String cloudStatus,
        String computeStatusReason,
        boolean cancellationPending,
        boolean cleanupPending
) {
}

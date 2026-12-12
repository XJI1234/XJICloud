package com.xjicloud.job;

import java.util.List;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TrainingJobRepository extends JpaRepository<TrainingJob, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select job from TrainingJob job where job.id = :id")
    Optional<TrainingJob> findForUpdateById(@Param("id") UUID id);

    Optional<TrainingJob> findByDatasetId(UUID datasetId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select job from TrainingJob job where job.datasetId = :datasetId")
    Optional<TrainingJob> findForUpdateByDatasetId(@Param("datasetId") UUID datasetId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select job from TrainingJob job where job.projectId = :projectId order by job.createdAt desc")
    List<TrainingJob> findForUpdateByProjectId(@Param("projectId") UUID projectId);

    List<TrainingJob> findByProjectIdOrderByCreatedAtDesc(UUID projectId);

    List<TrainingJob> findAllByOrderByCreatedAtDesc();

    @Query("select count(j) > 0 from TrainingJob j where j.status in (PENDING, UPLOADING, QUEUED, RUNNING) "
            + "or j.eciCancellationPending = true or (j.eciCleanupConfirmed = false and "
            + "(j.eciTaskId is not null or j.dispatchRequestSentAt is not null))")
    boolean hasUnfinishedTraining();

    long countByStatus(JobStatus status);

    List<TrainingJob> findByStatusIn(Collection<JobStatus> statuses);

    List<TrainingJob> findByEciCancellationPendingTrueAndEciTaskIdIsNull();

    List<TrainingJob> findByEciTaskIdNotNullAndStatusIn(Collection<JobStatus> statuses);

    void deleteByProjectId(UUID projectId);
}

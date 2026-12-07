package com.xjicloud.worker;

import com.xjicloud.auth.JwtService;
import com.xjicloud.common.BusinessException;
import com.xjicloud.config.WorkerProperties;
import com.xjicloud.worker.dto.JobCompleteRequest;
import com.xjicloud.worker.dto.JobFailRequest;
import com.xjicloud.worker.dto.JobProgressRequest;
import com.xjicloud.worker.dto.WorkerHeartbeatRequest;
import com.xjicloud.worker.dto.WorkerJobPayload;
import com.xjicloud.worker.dto.WorkerRegisterRequest;
import com.xjicloud.worker.dto.WorkerRegisterResponse;
import com.xjicloud.worker.dto.WorkerResponse;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WorkerService {

    private final WorkerNodeRepository workerNodeRepository;
    private final JwtService jwtService;
    private final WorkerProperties workerProperties;

    public WorkerService(
            WorkerNodeRepository workerNodeRepository,
            JwtService jwtService,
            WorkerProperties workerProperties
    ) {
        this.workerNodeRepository = workerNodeRepository;
        this.jwtService = jwtService;
        this.workerProperties = workerProperties;
    }

    @Transactional
    public WorkerRegisterResponse register(String sharedSecret, WorkerRegisterRequest request) {
        validateSharedSecret(sharedSecret);
        UUID workerId = UUID.randomUUID();
        WorkerNode worker = new WorkerNode();
        worker.setId(workerId);
        worker.setName(request.name().trim());
        worker.setGpuInfo(request.gpuInfo());
        worker.setStatus(WorkerStatus.IDLE);
        worker.setLastHeartbeat(Instant.now());
        workerNodeRepository.save(worker);

        String token = jwtService.generateWorkerToken(workerId, worker.getName());
        return new WorkerRegisterResponse(workerId, token);
    }

    @Transactional
    public void heartbeat(WorkerNode worker, WorkerHeartbeatRequest request) {
        worker.setLastHeartbeat(Instant.now());
        if (request.gpuInfo() != null && !request.gpuInfo().isBlank()) {
            worker.setGpuInfo(request.gpuInfo());
        }
        if (worker.getCurrentJobId() == null) {
            worker.setStatus(WorkerStatus.IDLE);
        }
        workerNodeRepository.save(worker);
    }

    @Transactional
    public WorkerJobPayload pollNextJob(WorkerNode worker) {
        heartbeat(worker, new WorkerHeartbeatRequest(worker.getGpuInfo()));
        worker.setStatus(WorkerStatus.IDLE);
        worker.setCurrentJobId(null);
        workerNodeRepository.save(worker);
        return null;
    }

    @Transactional
    public void reportProgress(WorkerNode worker, UUID jobId, JobProgressRequest request) {
        throw legacyTrainingDisabled();
    }

    @Transactional
    public void completeJob(WorkerNode worker, UUID jobId, JobCompleteRequest request) {
        throw legacyTrainingDisabled();
    }

    @Transactional
    public void failJob(WorkerNode worker, UUID jobId, JobFailRequest request) {
        throw legacyTrainingDisabled();
    }

    public List<WorkerResponse> listWorkers() {
        return workerNodeRepository.findAllByOrderByRegisteredAtDesc().stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public void forceOffline(UUID workerId) {
        WorkerNode worker = workerNodeRepository.findById(workerId)
                .orElseThrow(() -> new BusinessException("Worker 不存在", HttpStatus.NOT_FOUND));
        worker.setStatus(WorkerStatus.OFFLINE);
        worker.setCurrentJobId(null);
        workerNodeRepository.save(worker);
    }

    @Scheduled(fixedDelay = 30000)
    @Transactional
    public void markStaleWorkersOffline() {
        Instant threshold = Instant.now().minus(workerProperties.heartbeatTimeoutSec(), ChronoUnit.SECONDS);
        for (WorkerNode worker : workerNodeRepository.findAll()) {
            if (worker.getLastHeartbeat().isBefore(threshold) && worker.getStatus() != WorkerStatus.OFFLINE) {
                worker.setStatus(WorkerStatus.OFFLINE);
                workerNodeRepository.save(worker);
            }
        }
    }

    private void validateSharedSecret(String sharedSecret) {
        if (sharedSecret == null || !sharedSecret.equals(workerProperties.sharedSecret())) {
            throw new BusinessException("Worker 密钥无效", HttpStatus.UNAUTHORIZED);
        }
    }

    private BusinessException legacyTrainingDisabled() {
        return new BusinessException("旧版 Worker 训练接口已停用", HttpStatus.GONE);
    }

    private WorkerResponse toResponse(WorkerNode worker) {
        return new WorkerResponse(
                worker.getId(),
                worker.getName(),
                worker.getStatus(),
                worker.getGpuInfo(),
                worker.getLastHeartbeat(),
                worker.getCurrentJobId(),
                worker.getRegisteredAt()
        );
    }
}

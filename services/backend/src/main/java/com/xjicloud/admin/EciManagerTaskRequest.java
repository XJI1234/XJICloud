package com.xjicloud.admin;

import java.util.List;
import java.util.Map;

/**
 * 提交给 eci-manager 的任务请求。{@code provider} 决定云服务；{@code autodl} 仅 AUTODL 使用。
 */
public record EciManagerTaskRequest(
        String name,
        String image,
        List<String> command,
        List<String> args,
        Double cpu,
        Double memory,
        Integer gpu,
        String instanceType,
        String imageSnapshotId,
        String shmSize,
        String restartPolicy,
        Integer maxRuntimeSec,
        Map<String, String> env,
        String clientRequestId,
        Storage storage,
        String provider,
        Autodl autodl
) {
    public record Storage(String mode, List<String> inputKeys, String outputKey) {
    }

    /** AutoDL 官方 container_template 参数（随 provider=AUTODL 提交）。 */
    public record Autodl(
            String imageUuid,
            List<String> gpuNameSet,
            Integer cudaVersion,
            Integer gpuCount,
            Integer cpuNumFrom,
            Integer cpuNumTo,
            Integer memorySizeFromGiB,
            Integer memorySizeToGiB,
            Integer priceFromMilli,
            Integer priceToMilli,
            String deploymentType,
            Boolean reuseContainer
    ) {
    }

    /** 兼容旧调用方：不指定 provider（eci-manager 按 ALIYUN/ECI 处理）。 */
    public EciManagerTaskRequest(
            String name,
            String image,
            List<String> command,
            List<String> args,
            Double cpu,
            Double memory,
            Integer gpu,
            String instanceType,
            String imageSnapshotId,
            String shmSize,
            String restartPolicy,
            Integer maxRuntimeSec,
            Map<String, String> env,
            String clientRequestId,
            Storage storage) {
        this(name, image, command, args, cpu, memory, gpu, instanceType, imageSnapshotId, shmSize,
                restartPolicy, maxRuntimeSec, env, clientRequestId, storage, null, null);
    }
}

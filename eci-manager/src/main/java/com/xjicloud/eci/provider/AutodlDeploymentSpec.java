package com.xjicloud.eci.provider;

import java.util.List;

/**
 * AutoDL 私有云弹性部署 `container_template` 参数（官方 API 字段语义）。
 * <p>
 * 镜像与资源范围由服务端默认配置（backend YAML）决定；本服务只负责按官方字段映射。
 */
public record AutodlDeploymentSpec(
        /** 私有镜像 UUID（官方 `image_uuid`）。 */
        String imageUuid,
        /** 可调度 GPU 型号（官方 `gpu_name_set`）。 */
        List<String> gpuNameSet,
        /** 官方 `cuda_v`，如 118。 */
        Integer cudaVersion,
        /** 官方 `gpu_num`。 */
        Integer gpuCount,
        /** 官方 `cpu_num_from`（1 vCPU 单位）。 */
        Integer cpuNumFrom,
        Integer cpuNumTo,
        /** 官方 `memory_size_from`（GB）。 */
        Integer memorySizeFromGiB,
        Integer memorySizeToGiB,
        /** 官方 `price_from`（元 * 1000）。 */
        Integer priceFromMilli,
        Integer priceToMilli,
        /** 官方 `deployment_type`：Container / Job / ReplicaSet。 */
        String deploymentType,
        /** 官方 `reuse_container`。 */
        Boolean reuseContainer
) {
}

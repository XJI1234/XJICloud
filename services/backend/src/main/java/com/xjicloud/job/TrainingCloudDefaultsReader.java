package com.xjicloud.job;

import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * 两家云训练默认值的两个读取函数：校验后返回明确记录；缺失/非法时抛出可定位原因的异常。
 */
@Component
public class TrainingCloudDefaultsReader {

    private final TrainingCloudDefaults defaults;

    public TrainingCloudDefaultsReader(TrainingCloudDefaults defaults) {
        this.defaults = defaults;
    }

    /** 阿里云 ECI 默认资源与运行上限。 */
    public AliyunDefaults aliyun() {
        TrainingCloudDefaults.Aliyun aliyun = defaults.getClouds().getAliyun();
        requireText(aliyun.getInstanceType(), "阿里云", "instance-type");
        requirePositive(aliyun.getCpu(), "阿里云", "cpu");
        requirePositive(aliyun.getMemoryGib(), "阿里云", "memory-gib");
        requirePositive(aliyun.getGpu(), "阿里云", "gpu");
        requirePositive(aliyun.getShmSizeGib(), "阿里云", "shm-size-gib");
        requirePositive(aliyun.getMaxRuntimeSeconds(), "阿里云", "max-runtime-seconds");
        return new AliyunDefaults(
                aliyun.getImageSnapshotId() == null ? "" : aliyun.getImageSnapshotId().trim(),
                aliyun.getInstanceType().trim(),
                aliyun.getCpu(),
                aliyun.getMemoryGib(),
                aliyun.getGpu(),
                aliyun.getShmSizeGib() + "Gi",
                aliyun.getMaxRuntimeSeconds());
    }

    /** AutoDL 私有云弹性部署默认值；官方范围语义原样保留。 */
    public AutodlDefaults autodl() {
        TrainingCloudDefaults.Autodl autodl = defaults.getClouds().getAutodl();
        requireText(autodl.getImageUuid(), "AutoDL", "image-uuid");
        List<String> gpuNames = autodl.getGpuNameSet().stream()
                .filter(name -> StringUtils.hasText(name))
                .map(String::trim)
                .toList();
        if (gpuNames.isEmpty()) {
            throw missing("AutoDL", "gpu-name-set");
        }
        if (autodl.getCudaVersion() < 111 || autodl.getCudaVersion() > 1000) {
            throw new IllegalArgumentException("AutoDL 默认配置非法: cuda-version 须在 111 至 1000 之间");
        }
        requirePositive(autodl.getGpuCount(), "AutoDL", "gpu-count");
        requireRange(autodl.getCpuNumFrom(), autodl.getCpuNumTo(), "AutoDL", "cpu-num");
        requireRange(autodl.getMemorySizeFromGib(), autodl.getMemorySizeToGib(), "AutoDL", "memory-size");
        requireRange(autodl.getPriceFromMilli(), autodl.getPriceToMilli(), "AutoDL", "price");
        requireText(autodl.getDeploymentType(), "AutoDL", "deployment-type");
        requirePositive(autodl.getMaxRuntimeSeconds(), "AutoDL", "max-runtime-seconds");
        return new AutodlDefaults(
                autodl.getImageUuid().trim(),
                gpuNames,
                autodl.getCudaVersion(),
                autodl.getGpuCount(),
                autodl.getCpuNumFrom(),
                autodl.getCpuNumTo(),
                autodl.getMemorySizeFromGib(),
                autodl.getMemorySizeToGib(),
                autodl.getPriceFromMilli(),
                autodl.getPriceToMilli(),
                autodl.getDeploymentType().trim(),
                autodl.isReuseContainer(),
                autodl.getMaxRuntimeSeconds());
    }

    private static void requireText(String value, String cloud, String key) {
        if (!StringUtils.hasText(value)) {
            throw missing(cloud, key);
        }
    }

    private static void requirePositive(double value, String cloud, String key) {
        if (value <= 0) {
            throw missing(cloud, key);
        }
    }

    private static void requireRange(int from, int to, String cloud, String key) {
        if (from <= 0 || to <= 0) {
            throw missing(cloud, key + "-from/to");
        }
        if (from > to) {
            throw new IllegalArgumentException(cloud + " 默认配置非法: " + key + "-from > " + key + "-to");
        }
    }

    private static IllegalStateException missing(String cloud, String key) {
        return new IllegalStateException(cloud + " 默认配置缺失: training.clouds." + key);
    }

    /** 阿里云训练默认值（shmSize 已格式化为 ECI 需要的尺寸串）。 */
    public record AliyunDefaults(
            String imageSnapshotId,
            String instanceType,
            double cpu,
            double memoryGib,
            int gpu,
            String shmSize,
            int maxRuntimeSeconds) {
    }

    /** AutoDL 训练默认值（官方 container_template 字段）。 */
    public record AutodlDefaults(
            String imageUuid,
            List<String> gpuNameSet,
            int cudaVersion,
            int gpuCount,
            int cpuNumFrom,
            int cpuNumTo,
            int memorySizeFromGiB,
            int memorySizeToGiB,
            int priceFromMilli,
            int priceToMilli,
            String deploymentType,
            boolean reuseContainer,
            int maxRuntimeSeconds) {
    }
}

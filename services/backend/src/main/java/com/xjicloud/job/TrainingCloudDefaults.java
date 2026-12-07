package com.xjicloud.job;

import org.springframework.boot.context.properties.ConfigurationProperties;
import java.util.ArrayList;
import java.util.List;

/**
 * 绑定 `training.*` 的两家云训练默认配置（training-cloud-defaults.yml）。
 * <p>
 * 只由服务端维护；取值校验与缺失反馈见 {@link TrainingCloudDefaultsReader}。
 */
@ConfigurationProperties(prefix = "training")
public class TrainingCloudDefaults {

    private Clouds clouds = new Clouds();

    public Clouds getClouds() {
        return clouds;
    }

    public void setClouds(Clouds clouds) {
        this.clouds = clouds == null ? new Clouds() : clouds;
    }

    public static class Clouds {
        private Aliyun aliyun = new Aliyun();
        private Autodl autodl = new Autodl();

        public Aliyun getAliyun() {
            return aliyun;
        }

        public void setAliyun(Aliyun aliyun) {
            this.aliyun = aliyun == null ? new Aliyun() : aliyun;
        }

        public Autodl getAutodl() {
            return autodl;
        }

        public void setAutodl(Autodl autodl) {
            this.autodl = autodl == null ? new Autodl() : autodl;
        }
    }

    /** 阿里云 ECI 训练默认值。 */
    public static class Aliyun {
        private String imageSnapshotId = "";
        private String instanceType = "";
        private double cpu;
        private double memoryGib;
        private int gpu;
        private int shmSizeGib;
        private int maxRuntimeSeconds;

        public String getImageSnapshotId() {
            return imageSnapshotId;
        }

        public void setImageSnapshotId(String imageSnapshotId) {
            this.imageSnapshotId = imageSnapshotId;
        }

        public String getInstanceType() {
            return instanceType;
        }

        public void setInstanceType(String instanceType) {
            this.instanceType = instanceType;
        }

        public double getCpu() {
            return cpu;
        }

        public void setCpu(double cpu) {
            this.cpu = cpu;
        }

        public double getMemoryGib() {
            return memoryGib;
        }

        public void setMemoryGib(double memoryGib) {
            this.memoryGib = memoryGib;
        }

        public int getGpu() {
            return gpu;
        }

        public void setGpu(int gpu) {
            this.gpu = gpu;
        }

        public int getShmSizeGib() {
            return shmSizeGib;
        }

        public void setShmSizeGib(int shmSizeGib) {
            this.shmSizeGib = shmSizeGib;
        }

        public int getMaxRuntimeSeconds() {
            return maxRuntimeSeconds;
        }

        public void setMaxRuntimeSeconds(int maxRuntimeSeconds) {
            this.maxRuntimeSeconds = maxRuntimeSeconds;
        }
    }

    /** AutoDL 私有云弹性部署默认值（官方 container_template 字段）。 */
    public static class Autodl {
        private String imageUuid = "";
        private List<String> gpuNameSet = new ArrayList<>();
        private int cudaVersion;
        private int gpuCount;
        private int cpuNumFrom;
        private int cpuNumTo;
        private int memorySizeFromGib;
        private int memorySizeToGib;
        private int priceFromMilli;
        private int priceToMilli;
        private String deploymentType = "Container";
        private boolean reuseContainer = true;
        private int maxRuntimeSeconds;

        public String getImageUuid() {
            return imageUuid;
        }

        public void setImageUuid(String imageUuid) {
            this.imageUuid = imageUuid;
        }

        public List<String> getGpuNameSet() {
            return gpuNameSet;
        }

        public void setGpuNameSet(List<String> gpuNameSet) {
            this.gpuNameSet = gpuNameSet == null ? new ArrayList<>() : gpuNameSet;
        }

        public int getCudaVersion() {
            return cudaVersion;
        }

        public void setCudaVersion(int cudaVersion) {
            this.cudaVersion = cudaVersion;
        }

        public int getGpuCount() {
            return gpuCount;
        }

        public void setGpuCount(int gpuCount) {
            this.gpuCount = gpuCount;
        }

        public int getCpuNumFrom() {
            return cpuNumFrom;
        }

        public void setCpuNumFrom(int cpuNumFrom) {
            this.cpuNumFrom = cpuNumFrom;
        }

        public int getCpuNumTo() {
            return cpuNumTo;
        }

        public void setCpuNumTo(int cpuNumTo) {
            this.cpuNumTo = cpuNumTo;
        }

        public int getMemorySizeFromGib() {
            return memorySizeFromGib;
        }

        public void setMemorySizeFromGib(int memorySizeFromGib) {
            this.memorySizeFromGib = memorySizeFromGib;
        }

        public int getMemorySizeToGib() {
            return memorySizeToGib;
        }

        public void setMemorySizeToGib(int memorySizeToGib) {
            this.memorySizeToGib = memorySizeToGib;
        }

        public int getPriceFromMilli() {
            return priceFromMilli;
        }

        public void setPriceFromMilli(int priceFromMilli) {
            this.priceFromMilli = priceFromMilli;
        }

        public int getPriceToMilli() {
            return priceToMilli;
        }

        public void setPriceToMilli(int priceToMilli) {
            this.priceToMilli = priceToMilli;
        }

        public String getDeploymentType() {
            return deploymentType;
        }

        public void setDeploymentType(String deploymentType) {
            this.deploymentType = deploymentType;
        }

        public boolean isReuseContainer() {
            return reuseContainer;
        }

        public void setReuseContainer(boolean reuseContainer) {
            this.reuseContainer = reuseContainer;
        }

        public int getMaxRuntimeSeconds() {
            return maxRuntimeSeconds;
        }

        public void setMaxRuntimeSeconds(int maxRuntimeSeconds) {
            this.maxRuntimeSeconds = maxRuntimeSeconds;
        }
    }
}

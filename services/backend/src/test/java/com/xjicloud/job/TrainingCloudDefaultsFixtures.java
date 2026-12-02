package com.xjicloud.job;

import java.util.List;

/**
 * 测试夹具：两家云训练默认值，避免测试依赖资源文件内容。
 */
public final class TrainingCloudDefaultsFixtures {

    private TrainingCloudDefaultsFixtures() {
    }

    public static TrainingCloudDefaultsReader reader() {
        return new TrainingCloudDefaultsReader(defaults());
    }

    public static TrainingCloudDefaults defaults() {
        TrainingCloudDefaults defaults = new TrainingCloudDefaults();
        TrainingCloudDefaults.Aliyun aliyun = defaults.getClouds().getAliyun();
        aliyun.setInstanceType("ecs.gn7i-c16g1.4xlarge");
        aliyun.setCpu(16);
        aliyun.setMemoryGib(60);
        aliyun.setGpu(1);
        aliyun.setShmSizeGib(8);
        aliyun.setMaxRuntimeSeconds(21600);
        TrainingCloudDefaults.Autodl autodl = defaults.getClouds().getAutodl();
        autodl.setImageUuid("image-fixture-001");
        autodl.setGpuNameSet(List.of("RTX 4090"));
        autodl.setCudaVersion(118);
        autodl.setGpuCount(1);
        autodl.setCpuNumFrom(4);
        autodl.setCpuNumTo(16);
        autodl.setMemorySizeFromGib(16);
        autodl.setMemorySizeToGib(64);
        autodl.setPriceFromMilli(100);
        autodl.setPriceToMilli(9000);
        autodl.setDeploymentType("Container");
        autodl.setReuseContainer(true);
        autodl.setMaxRuntimeSeconds(21600);
        return defaults;
    }

    /** 切片测试用：用夹具默认值提供 reader，避免测试依赖资源文件内容。 */
    @org.springframework.boot.test.context.TestConfiguration
    public static class Config {
        @org.springframework.context.annotation.Bean
        public TrainingCloudDefaultsReader trainingCloudDefaultsReader() {
            return reader();
        }
    }

    /** 阿里云默认值完整、AutoDL 全空：用于验证缺失配置的失败反馈。 */
    public static TrainingCloudDefaultsReader missingAutodlReader() {
        TrainingCloudDefaults defaults = defaults();
        defaults.getClouds().getAutodl().setImageUuid("");
        defaults.getClouds().getAutodl().setGpuNameSet(List.of());
        return new TrainingCloudDefaultsReader(defaults);
    }
}

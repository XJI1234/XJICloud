package com.xjicloud.job;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 两家云默认值读取：校验与可定位的缺失反馈。
 */
class TrainingCloudDefaultsReaderTest {

    @Test
    void aliyunDefaultsExposeConfiguredResourcesAndRuntime() {
        TrainingCloudDefaultsReader.AliyunDefaults aliyun = TrainingCloudDefaultsFixtures.reader().aliyun();

        assertThat(aliyun.instanceType()).isEqualTo("ecs.gn7i-c16g1.4xlarge");
        assertThat(aliyun.cpu()).isEqualTo(16);
        assertThat(aliyun.memoryGib()).isEqualTo(60);
        assertThat(aliyun.gpu()).isEqualTo(1);
        assertThat(aliyun.shmSize()).isEqualTo("8Gi");
        assertThat(aliyun.maxRuntimeSeconds()).isEqualTo(21600);
        assertThat(aliyun.imageSnapshotId()).isEmpty();
    }

    @Test
    void autodlDefaultsKeepOfficialRangeSemantics() {
        TrainingCloudDefaultsReader.AutodlDefaults autodl = TrainingCloudDefaultsFixtures.reader().autodl();

        assertThat(autodl.imageUuid()).isEqualTo("image-fixture-001");
        assertThat(autodl.gpuNameSet()).containsExactly("RTX 4090");
        assertThat(autodl.cudaVersion()).isEqualTo(118);
        assertThat(autodl.gpuCount()).isEqualTo(1);
        assertThat(autodl.cpuNumFrom()).isEqualTo(4);
        assertThat(autodl.cpuNumTo()).isEqualTo(16);
        assertThat(autodl.memorySizeFromGiB()).isEqualTo(16);
        assertThat(autodl.memorySizeToGiB()).isEqualTo(64);
        assertThat(autodl.priceFromMilli()).isEqualTo(100);
        assertThat(autodl.priceToMilli()).isEqualTo(9000);
        assertThat(autodl.deploymentType()).isEqualTo("Container");
        assertThat(autodl.reuseContainer()).isTrue();
        assertThat(autodl.maxRuntimeSeconds()).isEqualTo(21600);
    }

    @Test
    void missingAutoDlImageUuidFailsWithLocatableReason() {
        assertThatThrownBy(() -> TrainingCloudDefaultsFixtures.missingAutodlReader().autodl())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("AutoDL 默认配置缺失: training.clouds.image-uuid");
    }

    @Test
    void missingAutoDlGpuNamesFailsWithLocatableReason() {
        TrainingCloudDefaults defaults = TrainingCloudDefaultsFixtures.defaults();
        defaults.getClouds().getAutodl().setGpuNameSet(List.of(" "));

        assertThatThrownBy(() -> new TrainingCloudDefaultsReader(defaults).autodl())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("training.clouds.gpu-name-set");
    }

    @Test
    void invalidAutoDlRangeFailsInsteadOfSilentlyClamping() {
        TrainingCloudDefaults defaults = TrainingCloudDefaultsFixtures.defaults();
        defaults.getClouds().getAutodl().setCpuNumFrom(16);
        defaults.getClouds().getAutodl().setCpuNumTo(4);

        assertThatThrownBy(() -> new TrainingCloudDefaultsReader(defaults).autodl())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("cpu-num-from");
    }

    @Test
    void cudaVersionAcceptsInclusiveBoundsAndRejectsOutsideRange() {
        TrainingCloudDefaults defaults = TrainingCloudDefaultsFixtures.defaults();
        var autodl = defaults.getClouds().getAutodl();
        var reader = new TrainingCloudDefaultsReader(defaults);
        for (int version : new int[]{111, 1000}) {
            autodl.setCudaVersion(version);
            assertThat(reader.autodl().cudaVersion()).isEqualTo(version);
        }
        for (int version : new int[]{110, 1001}) {
            autodl.setCudaVersion(version);
            assertThatThrownBy(reader::autodl).isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("cuda-version");
        }
    }

    @Test
    void missingAliyunInstanceTypeFailsWithLocatableReason() {
        TrainingCloudDefaults defaults = TrainingCloudDefaultsFixtures.defaults();
        defaults.getClouds().getAliyun().setInstanceType("");

        assertThatThrownBy(() -> new TrainingCloudDefaultsReader(defaults).aliyun())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("阿里云 默认配置缺失: training.clouds.instance-type");
    }
}

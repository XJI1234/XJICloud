package com.xjicloud.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.xjicloud.admin.dto.AutoDlDiagnosticsDtos.AutoDlTaskDefaultProperty;
import com.xjicloud.config.SystemConfigRepository;
import com.xjicloud.config.SystemConfig;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.SystemEnvironmentPropertySource;
import org.springframework.mock.env.MockEnvironment;

class AutoDlTaskDefaultsServiceTest {

    @Test
    void diagnosticsIdentifyCudaValuesOutsideSupportedRange() {
        var environment = new MockEnvironment();
        var repository = mock(SystemConfigRepository.class);
        for (int version : new int[]{110, 111, 1000, 1001}) {
            environment.getPropertySources().remove("config resource cuda-test");
            environment.getPropertySources().addFirst(new MapPropertySource("config resource cuda-test",
                    Map.of("training.clouds.autodl.cuda-version", Integer.toString(version))));
            var cuda = propertyByKey(new AutoDlTaskDefaultsService(environment, repository).getProperties(),
                    "training.clouds.autodl.cuda-version");
            assertThat(cuda.status()).isEqualTo(version == 110 || version == 1001 ? "invalid" : "valid");
        }
    }

    @Test
    void savedRuntimeSettingsOverrideConfigurationFileInDiagnostics() {
        MockEnvironment environment = new MockEnvironment();
        environment.setProperty("training.clouds.autodl.cuda-version", "122");
        SystemConfigRepository repository = mock(SystemConfigRepository.class);
        SystemConfig config = new SystemConfig();
        config.setConfigValue("""
                {"maxSteps":1000,"aliyunEnabled":false,"autodlEnabled":true,
                 "defaultProvider":"AUTODL","aliyun":{},"autodl":{
                 "imageUuid":"image-new","gpuNameSet":["A10"],"cudaVersion":128,
                 "gpuCount":1,"cpuNumFrom":1,"cpuNumTo":8,"memorySizeFromGib":1,
                 "memorySizeToGib":32,"priceFromMilli":100,"priceToMilli":1000,
                 "deploymentType":"Container","reuseContainer":false,"maxRuntimeSeconds":600,"maxSteps":1000}}
                """);
        when(repository.findById(TrainingSettingsService.KEY)).thenReturn(Optional.of(config));
        var properties = new AutoDlTaskDefaultsService(environment, repository).getProperties();
        var cuda = propertyByKey(properties, "training.clouds.autodl.cuda-version");
        assertThat(cuda.value()).isEqualTo(128);
        assertThat(cuda.source()).isEqualTo("database");
        assertThat(propertyByKey(properties, "training.clouds.autodl.image-uuid").value()).isEqualTo("image-new");
    }

    /** 真实缺失值保持 null，显式空值保持空串并保留来源。 */
    @Test
    void missingValueIsNullWhileExplicitEmptyValueKeepsSource() {
        MockEnvironment environment = new MockEnvironment();
        environment.getPropertySources().addFirst(new SystemEnvironmentPropertySource(
                "systemEnvironment",
                Map.of(
                        "TRAINING_CLOUDS_AUTODL_DEPLOYMENT_TYPE", "",
                        "TRAINING_CLOUDS_AUTODL_GPUNAMESET_0_", "A100",
                        "TRAINING_CLOUDS_AUTODL_GPUNAMESET_1_", "H100"
                )
        ));
        SystemConfigRepository repository = mock(SystemConfigRepository.class);
        when(repository.findAllById(any())).thenReturn(List.of());

        List<AutoDlTaskDefaultProperty> properties = new AutoDlTaskDefaultsService(environment, repository)
                .getProperties();
        AutoDlTaskDefaultProperty imageUuid = propertyByKey(
                properties, "training.clouds.autodl.image-uuid");
        AutoDlTaskDefaultProperty gpuNameSet = propertyByKey(
                properties, "training.clouds.autodl.gpu-name-set");
        AutoDlTaskDefaultProperty deploymentType = propertyByKey(
                properties,
                "training.clouds.autodl.deployment-type"
        );

        assertThat(imageUuid.value()).isNull();
        assertThat(imageUuid.status()).isEqualTo("missing");
        assertThat(imageUuid.source()).isEqualTo("missing");
        assertThat(gpuNameSet.value()).isEqualTo(List.of("A100", "H100"));
        assertThat(gpuNameSet.status()).isEqualTo("valid");
        assertThat(gpuNameSet.source()).isEqualTo("environment");
        assertThat(deploymentType.value()).isEqualTo("");
        assertThat(deploymentType.status()).isEqualTo("missing");
        assertThat(deploymentType.source()).isEqualTo("environment");
    }

    /** 未知属性源不能冒充环境变量来源。 */
    @Test
    void unknownPropertySourceIsNotLabeledAsEnvironment() {
        MockEnvironment environment = new MockEnvironment();
        environment.getPropertySources().addFirst(new MapPropertySource(
                "custom-unknown-source",
                Map.of("training.clouds.autodl.image-uuid", "custom-image")
        ));
        SystemConfigRepository repository = mock(SystemConfigRepository.class);
        when(repository.findAllById(any())).thenReturn(List.of());

        AutoDlTaskDefaultProperty imageUuid = propertyByKey(
                new AutoDlTaskDefaultsService(environment, repository).getProperties(),
                "training.clouds.autodl.image-uuid"
        );

        assertThat(imageUuid.source())
                .isIn("database", "environment", "configuration-file", "missing")
                .isNotEqualTo("environment");
    }

    /** 按完整 key 查找诊断属性，缺失时让测试直接失败。 */
    private static AutoDlTaskDefaultProperty propertyByKey(
            List<AutoDlTaskDefaultProperty> properties,
            String key
    ) {
        return properties.stream()
                .filter(property -> key.equals(property.key()))
                .findFirst()
                .orElseThrow();
    }
}

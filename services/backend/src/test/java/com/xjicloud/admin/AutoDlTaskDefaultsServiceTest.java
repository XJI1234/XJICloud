package com.xjicloud.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.xjicloud.admin.dto.AutoDlDiagnosticsDtos.AutoDlTaskDefaultProperty;
import com.xjicloud.config.SystemConfigRepository;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.MapPropertySource;
import org.springframework.mock.env.MockEnvironment;

class AutoDlTaskDefaultsServiceTest {

    /** 真实缺失值保持 null，显式空值保持空串并保留来源。 */
    @Test
    void missingValueIsNullWhileExplicitEmptyValueKeepsSource() {
        MockEnvironment environment = new MockEnvironment();
        environment.getPropertySources().addFirst(new MapPropertySource(
                "test properties",
                Map.of("training.clouds.autodl.deployment-type", "")
        ));
        SystemConfigRepository repository = mock(SystemConfigRepository.class);
        when(repository.findAllById(any())).thenReturn(List.of());

        List<AutoDlTaskDefaultProperty> properties = new AutoDlTaskDefaultsService(environment, repository)
                .getProperties();
        AutoDlTaskDefaultProperty maxRuntime = propertyByKey(
                properties,
                "training.clouds.autodl.max-runtime-seconds"
        );
        AutoDlTaskDefaultProperty deploymentType = propertyByKey(
                properties,
                "training.clouds.autodl.deployment-type"
        );

        assertThat(maxRuntime.value()).isNull();
        assertThat(maxRuntime.status()).isEqualTo("missing");
        assertThat(maxRuntime.source()).isEqualTo("missing");
        assertThat(deploymentType.value()).isEqualTo("");
        assertThat(deploymentType.status()).isEqualTo("missing");
        assertThat(deploymentType.source()).isEqualTo("environment");
    }

    /** 未识别的属性源不能伪装成环境变量来源。 */
    @Test
    void unknownPropertySourceIsNotLabeledAsEnvironment() {
        MockEnvironment environment = new MockEnvironment();
        environment.getPropertySources().addFirst(new MapPropertySource(
                "custom-unknown-source",
                Map.of("training.clouds.autodl.image-uuid", "custom-image")
        ));
        SystemConfigRepository repository = mock(SystemConfigRepository.class);
        when(repository.findAllById(any())).thenReturn(List.of());

        AutoDlTaskDefaultProperty imageUuid = new AutoDlTaskDefaultsService(environment, repository)
                .getProperties()
                .stream()
                .filter(property -> "training.clouds.autodl.image-uuid".equals(property.key()))
                .findFirst()
                .orElseThrow();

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

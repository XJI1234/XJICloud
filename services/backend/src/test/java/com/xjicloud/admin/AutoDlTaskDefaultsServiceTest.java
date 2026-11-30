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
}

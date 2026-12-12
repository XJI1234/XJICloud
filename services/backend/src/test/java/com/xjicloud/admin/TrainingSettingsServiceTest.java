package com.xjicloud.admin;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.xjicloud.common.BusinessException;
import com.xjicloud.config.EciManagerProperties;
import com.xjicloud.config.SystemConfigRepository;
import com.xjicloud.job.TrainingCloudDefaultsFixtures;
import com.xjicloud.job.TrainingProvider;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import com.xjicloud.config.SystemConfig;

class TrainingSettingsServiceTest {
    @Test
    void legacyAutodlSettingsWithoutStepsDefaultButExplicitZeroIsPreserved() throws Exception {
        SystemConfigRepository repository = mock(SystemConfigRepository.class);
        ObjectMapper mapper = new ObjectMapper();
        var service = new TrainingSettingsService(repository, TrainingCloudDefaultsFixtures.defaults(),
                new EciManagerProperties("", "", null, null, "registry.example/worker:test"), mapper);
        var json = (com.fasterxml.jackson.databind.node.ObjectNode) mapper.valueToTree(service.get());
        var autodl = (com.fasterxml.jackson.databind.node.ObjectNode) json.path("autodl");
        autodl.remove("maxSteps");
        SystemConfig row = new SystemConfig();
        row.setConfigValue(mapper.writeValueAsString(json));
        when(repository.findById(TrainingSettingsService.KEY)).thenReturn(Optional.of(row));

        assertThat(service.get().autodl().maxSteps()).isEqualTo(15000);
        autodl.put("maxSteps", 0);
        row.setConfigValue(mapper.writeValueAsString(json));
        assertThat(service.get().autodl().maxSteps()).isZero();
        assertThatThrownBy(() -> service.validateProvider(service.get(), TrainingProvider.AUTODL))
                .isInstanceOf(BusinessException.class);
    }
    @Test
    void autodlCudaRangeUsesInclusiveVersionCodeBoundaries() {
        var service = new TrainingSettingsService(mock(SystemConfigRepository.class),
                TrainingCloudDefaultsFixtures.defaults(),
                new EciManagerProperties("", "", null, null, "registry.example/worker:test"), new ObjectMapper());
        var original = service.get();
        var d = original.autodl();
        for (int version : new int[]{110, 111, 1000, 1001}) {
            var candidate = new TrainingSettingsService.Autodl(d.imageUuid(), d.gpuNameSet(), version,
                    d.gpuCount(), d.cpuNumFrom(), d.cpuNumTo(), d.memorySizeFromGib(), d.memorySizeToGib(),
                    d.priceFromMilli(), d.priceToMilli(), d.deploymentType(), d.reuseContainer(), d.maxRuntimeSeconds(), d.maxSteps());
            var settings = new TrainingSettingsService.Settings(original.maxSteps(), original.aliyunEnabled(),
                    original.autodlEnabled(), original.defaultProvider(), original.aliyun(), candidate);
            if (version == 110 || version == 1001) {
                assertThatThrownBy(() -> service.validateProvider(settings, TrainingProvider.AUTODL))
                        .isInstanceOf(BusinessException.class).hasMessageContaining("CUDA");
            } else {
                service.validateProvider(settings, TrainingProvider.AUTODL);
            }
        }
    }
    @Test
    void savesAtomicallyAndRejectsStaleRevisions() {
        SystemConfigRepository repository = mock(SystemConfigRepository.class);
        when(repository.findById(TrainingSettingsService.KEY)).thenReturn(Optional.empty());
        var service = new TrainingSettingsService(repository, TrainingCloudDefaultsFixtures.defaults(),
                new EciManagerProperties("", "", null, null, "registry.example/worker:test"), new ObjectMapper());
        var initial = service.view();
        var saved = service.save(new TrainingSettingsService.Update(initial.settings(), initial.revision()));
        verify(repository).insertNew(eq(TrainingSettingsService.KEY), anyString(), any());
        SystemConfig row = new SystemConfig();
        try { row.setConfigValue(new ObjectMapper().writeValueAsString(initial.settings())); }
        catch (Exception ex) { throw new AssertionError(ex); }
        when(repository.findById(TrainingSettingsService.KEY)).thenReturn(Optional.of(row));
        assertThat(service.view().settings()).isEqualTo(initial.settings());
        assertThatThrownBy(() -> service.save(new TrainingSettingsService.Update(initial.settings(), "default")))
                .isInstanceOf(BusinessException.class);
        assertThat(saved.revision()).isNotEqualTo("default");
    }
    @Test
    void fallsBackToConfiguredValuesAndRejectsInvalidStepsAndProviderPolicy() {
        SystemConfigRepository repository = mock(SystemConfigRepository.class);
        when(repository.findById(TrainingSettingsService.KEY)).thenReturn(Optional.empty());
        var service = new TrainingSettingsService(repository, TrainingCloudDefaultsFixtures.defaults(),
                new EciManagerProperties("", "", null, null, "registry.example/worker:test"), new ObjectMapper());
        var settings = service.get();
        assertThat(settings.aliyun().image()).isEqualTo("registry.example/worker:test");
        assertThat(settings.maxSteps()).isEqualTo(15000);
        assertThat(service.resolveProvider(settings, null)).isEqualTo(TrainingProvider.AUTODL);
        assertThatThrownBy(() -> service.validate(new TrainingSettingsService.Settings(
                0, true, true, TrainingProvider.ALIYUN, settings.aliyun(), settings.autodl())))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.validate(new TrainingSettingsService.Settings(
                1000, false, true, TrainingProvider.ALIYUN, settings.aliyun(), settings.autodl())))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.resolveProvider(new TrainingSettingsService.Settings(
                1000, false, true, TrainingProvider.AUTODL, settings.aliyun(), settings.autodl()), TrainingProvider.ALIYUN))
                .isInstanceOf(BusinessException.class);
        var invalidAliyun = new TrainingSettingsService.Aliyun("", "", "", 0, 0, 0, 0, 0);
        var disabled = new TrainingSettingsService.Settings(1000, false, true, TrainingProvider.AUTODL,
                invalidAliyun, settings.autodl());
        assertThatThrownBy(() -> service.validate(disabled)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.validateProvider(disabled, TrainingProvider.ALIYUN))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void canDisableUnconfiguredProviderWithoutChangingItsConfiguration() {
        SystemConfigRepository repository = mock(SystemConfigRepository.class);
        when(repository.findById(TrainingSettingsService.KEY)).thenReturn(Optional.empty());
        var service = new TrainingSettingsService(repository, TrainingCloudDefaultsFixtures.defaults(),
                new EciManagerProperties("", "", null, null, ""), new ObjectMapper());
        var initial = service.get();
        var onlyAutodl = new TrainingSettingsService.Settings(1000, false, true, TrainingProvider.AUTODL,
                initial.aliyun(), initial.autodl());
        assertThat(service.save(new TrainingSettingsService.Update(onlyAutodl, "default")).settings()).isEqualTo(onlyAutodl);
    }
}

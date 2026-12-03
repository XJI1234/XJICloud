package com.xjicloud.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.xjicloud.config.SystemConfig;
import com.xjicloud.config.SystemConfigRepository;
import com.xjicloud.oss.OssStorageService;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class CloudAccessKeyMigrationTest {

    private static final String FAKE_AK = "LTAIplatform0001";
    private static final String FAKE_SK = "platform-secret-not-real";

    private CloudAccessKeyRepository repository;
    private SystemConfigRepository systemConfigRepository;

    @BeforeEach
    void setUp() {
        repository = mock(CloudAccessKeyRepository.class);
        systemConfigRepository = mock(SystemConfigRepository.class);
        when(repository.findAllByOrderByCreatedAtDesc()).thenReturn(List.of());
        when(systemConfigRepository.findById(anyString())).thenReturn(Optional.empty());
        when(systemConfigRepository.save(any(SystemConfig.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(repository.save(any(CloudAccessKey.class))).thenAnswer(invocation -> {
            CloudAccessKey key = invocation.getArgument(0);
            if (key.getId() == null) {
                key.setId(UUID.randomUUID());
            }
            return key;
        });
    }

    @Test
    void importsPlatformOssCredentialAsCurrentAndKeepsLegacyValues() {
        when(systemConfigRepository.findById(OssStorageService.KEY_ACCESS_KEY))
                .thenReturn(Optional.of(config(OssStorageService.KEY_ACCESS_KEY, FAKE_AK)));
        when(systemConfigRepository.findById(OssStorageService.KEY_SECRET_KEY))
                .thenReturn(Optional.of(config(OssStorageService.KEY_SECRET_KEY, FAKE_SK)));
        when(repository.existsByName("Platform OSS")).thenReturn(false);

        new CloudAccessKeyResourceMigration(repository, systemConfigRepository).run(null);

        ArgumentCaptor<CloudAccessKey> savedKey = ArgumentCaptor.forClass(CloudAccessKey.class);
        verify(repository).save(savedKey.capture());
        assertEquals("Platform OSS", savedKey.getValue().getName());
        assertEquals(FAKE_AK, savedKey.getValue().getAccessKeyId());
        assertEquals(FAKE_SK, savedKey.getValue().getSecret());
        assertEquals(EnumSet.of(CloudResource.OSS), savedKey.getValue().getResources());

        ArgumentCaptor<SystemConfig> savedConfig = ArgumentCaptor.forClass(SystemConfig.class);
        verify(systemConfigRepository).save(savedConfig.capture());
        assertEquals(OssAccessCredentialService.OSS_CURRENT_CONFIG_KEY, savedConfig.getValue().getConfigKey());
        assertEquals(savedKey.getValue().getId().toString(), savedConfig.getValue().getConfigValue());
        verify(systemConfigRepository, never()).delete(any(SystemConfig.class));
    }

    @Test
    void splitsSharedCredentialAndMovesCurrentEciSelectionToClone() {
        UUID originalId = UUID.randomUUID();
        CloudAccessKey shared = sharedKey(originalId, "shared");
        when(repository.findAllByOrderByCreatedAtDesc()).thenReturn(List.of(shared));
        when(repository.existsByName("shared (ECI)")).thenReturn(false);
        when(repository.existsById(originalId)).thenReturn(true);
        when(systemConfigRepository.findById(OssAccessCredentialService.OSS_CURRENT_CONFIG_KEY))
                .thenReturn(Optional.of(config(OssAccessCredentialService.OSS_CURRENT_CONFIG_KEY, originalId.toString())));
        when(systemConfigRepository.findById(CloudAccessKeyService.currentConfigKey(CloudResource.ECI_OPENAPI)))
                .thenReturn(Optional.of(config(
                        CloudAccessKeyService.currentConfigKey(CloudResource.ECI_OPENAPI),
                        originalId.toString()
                )));

        new CloudAccessKeyResourceMigration(repository, systemConfigRepository).run(null);

        ArgumentCaptor<CloudAccessKey> savedKeys = ArgumentCaptor.forClass(CloudAccessKey.class);
        verify(repository, times(2)).save(savedKeys.capture());
        CloudAccessKey oss = savedKeys.getAllValues().stream()
                .filter(key -> key.getId().equals(originalId))
                .findFirst()
                .orElseThrow();
        CloudAccessKey eci = savedKeys.getAllValues().stream()
                .filter(key -> !key.getId().equals(originalId))
                .findFirst()
                .orElseThrow();
        assertEquals(EnumSet.of(CloudResource.OSS), oss.getResources());
        assertEquals(EnumSet.of(CloudResource.ECI_OPENAPI), eci.getResources());
        assertEquals("shared (ECI)", eci.getName());

        ArgumentCaptor<SystemConfig> savedConfigs = ArgumentCaptor.forClass(SystemConfig.class);
        verify(systemConfigRepository).save(savedConfigs.capture());
        assertEquals(CloudAccessKeyService.currentConfigKey(CloudResource.ECI_OPENAPI),
                savedConfigs.getValue().getConfigKey());
        assertEquals(eci.getId().toString(), savedConfigs.getValue().getConfigValue());
    }

    private static CloudAccessKey sharedKey(UUID id, String name) {
        CloudAccessKey key = new CloudAccessKey();
        key.setId(id);
        key.setName(name);
        key.setAccessKeyId(FAKE_AK);
        key.setSecret(FAKE_SK);
        key.setResources(EnumSet.of(CloudResource.ECI_OPENAPI, CloudResource.OSS));
        key.setCreatedAt(Instant.parse("2026-11-30T12:00:00Z"));
        key.setUpdatedAt(Instant.parse("2026-11-30T12:00:00Z"));
        return key;
    }

    private static SystemConfig config(String key, String value) {
        SystemConfig config = new SystemConfig();
        config.setConfigKey(key);
        config.setConfigValue(value);
        config.setUpdatedAt(Instant.parse("2026-11-30T12:00:00Z"));
        return config;
    }
}

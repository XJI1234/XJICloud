package com.xjicloud.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.xjicloud.config.OssProperties;
import com.xjicloud.config.SystemConfig;
import com.xjicloud.config.SystemConfigRepository;
import com.xjicloud.oss.OssStorageService;
import java.time.Instant;
import java.util.EnumSet;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class OssStorageServiceCredentialTest {

    @Test
    void reloadUsesCurrentOssAccessCredentialInsteadOfLegacyConfigKeys() {
        UUID id = UUID.randomUUID();
        SystemConfigRepository systemConfigRepository = mock(SystemConfigRepository.class);
        CloudAccessKeyRepository credentialRepository = mock(CloudAccessKeyRepository.class);
        when(systemConfigRepository.findById(anyString())).thenReturn(Optional.empty());
        when(systemConfigRepository.findById(OssAccessCredentialService.OSS_CURRENT_CONFIG_KEY))
                .thenReturn(Optional.of(config(OssAccessCredentialService.OSS_CURRENT_CONFIG_KEY, id.toString())));
        CloudAccessKey key = new CloudAccessKey();
        key.setId(id);
        key.setName("selected");
        key.setAccessKeyId("LTAIselected0001");
        key.setSecret("selected-secret-not-real");
        key.setResources(EnumSet.of(CloudResource.OSS));
        key.setCreatedAt(Instant.parse("2026-11-30T12:00:00Z"));
        key.setUpdatedAt(Instant.parse("2026-11-30T12:00:00Z"));
        when(credentialRepository.findById(id)).thenReturn(Optional.of(key));

        OssStorageService service = new OssStorageService(
                new OssProperties(
                        "http://127.0.0.1:19000",
                        "us-east-1",
                        "legacy-bucket",
                        "legacy-key",
                        "legacy-secret",
                        true,
                        60
                ),
                systemConfigRepository,
                credentialRepository
        );
        service.reloadClients();

        assertEquals("LTAIselected0001", service.getRuntimeConfig().accessKey());
        assertEquals("selected-secret-not-real", service.getRuntimeConfig().secretKey());
        assertEquals("legacy-bucket", service.getRuntimeConfig().bucket());
    }

    @Test
    void applyCredentialHotSwitchesKeyWithoutChangingBucket() {
        SystemConfigRepository systemConfigRepository = mock(SystemConfigRepository.class);
        CloudAccessKeyRepository credentialRepository = mock(CloudAccessKeyRepository.class);
        when(systemConfigRepository.findById(anyString())).thenReturn(Optional.empty());
        OssStorageService service = new OssStorageService(
                new OssProperties(
                        "http://127.0.0.1:19000",
                        "us-east-1",
                        "shared-bucket",
                        "legacy-key",
                        "legacy-secret",
                        true,
                        60
                ),
                systemConfigRepository,
                credentialRepository
        );
        service.reloadClients();

        service.applyCredential("LTAIrotated0001", "rotated-secret-not-real");

        assertEquals("LTAIrotated0001", service.getRuntimeConfig().accessKey());
        assertEquals("rotated-secret-not-real", service.getRuntimeConfig().secretKey());
        assertEquals("shared-bucket", service.getRuntimeConfig().bucket());
    }

    @Test
    void updateConfigPersistsPublicEciAndAutodlEndpointsWithoutStoringCredentials() {
        SystemConfigRepository systemConfigRepository = mock(SystemConfigRepository.class);
        CloudAccessKeyRepository credentialRepository = mock(CloudAccessKeyRepository.class);
        when(systemConfigRepository.findById(anyString())).thenReturn(Optional.empty());
        when(systemConfigRepository.save(any(SystemConfig.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        OssStorageService service = new OssStorageService(
                new OssProperties(
                        "https://public-oss.example.com",
                        "cn-hangzhou",
                        "shared-bucket",
                        "legacy-key",
                        "legacy-secret",
                        false,
                        1440
                ),
                systemConfigRepository,
                credentialRepository
        );

        service.updateConfig(Map.of(
                "endpoint", "https://public-oss.example.com",
                "eciEndpoint", "https://eci-oss.internal.example.com",
                "autodlEndpoint", "https://autodl-oss.example.com",
                "region", "cn-hangzhou",
                "bucket", "shared-bucket"
        ), "admin");

        ArgumentCaptor<SystemConfig> saved = ArgumentCaptor.forClass(SystemConfig.class);
        verify(systemConfigRepository, atLeastOnce()).save(saved.capture());
        Map<String, String> values = saved.getAllValues().stream().collect(Collectors.toMap(
                SystemConfig::getConfigKey,
                SystemConfig::getConfigValue
        ));
        assertEquals("https://public-oss.example.com", values.get("oss.endpoint"));
        assertEquals("https://eci-oss.internal.example.com", values.get("oss.eci-endpoint"));
        assertEquals("https://autodl-oss.example.com", values.get("oss.autodl-endpoint"));
        assertFalse(values.containsKey("oss.access-key"));
        assertFalse(values.containsKey("oss.secret-key"));
    }

    private static SystemConfig config(String key, String value) {
        SystemConfig config = new SystemConfig();
        config.setConfigKey(key);
        config.setConfigValue(value);
        config.setUpdatedAt(Instant.parse("2026-11-30T12:00:00Z"));
        return config;
    }
}

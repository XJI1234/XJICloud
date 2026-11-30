package com.xjicloud.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.xjicloud.admin.dto.OssAccessCredentialDtos.CreateOssAccessCredentialRequest;
import com.xjicloud.admin.dto.OssAccessCredentialDtos.RenameOssAccessCredentialRequest;
import com.xjicloud.common.BusinessException;
import com.xjicloud.config.SystemConfig;
import com.xjicloud.config.SystemConfigRepository;
import com.xjicloud.oss.OssRuntimeConfig;
import com.xjicloud.oss.OssStorageService;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;

class OssAccessCredentialServiceTest {

    private static final String FAKE_AK = "LTAItestkey0001";
    private static final String FAKE_SK = "test-secret-value-not-real";
    private static final String PUBLIC_ENDPOINT = "https://public-oss.example.com";
    private static final String ECI_ENDPOINT = "https://eci-oss.internal.example.com";
    private static final String AUTODL_ENDPOINT = "https://autodl-oss.example.com";

    private CloudAccessKeyRepository repository;
    private SystemConfigRepository systemConfigRepository;
    private OssStorageService ossStorageService;
    private EciManagerClient eciManagerClient;
    private OssAccessCredentialService service;

    @BeforeEach
    void setUp() {
        repository = mock(CloudAccessKeyRepository.class);
        systemConfigRepository = mock(SystemConfigRepository.class);
        ossStorageService = mock(OssStorageService.class);
        eciManagerClient = mock(EciManagerClient.class);
        when(systemConfigRepository.findById(anyString())).thenReturn(Optional.empty());
        service = new OssAccessCredentialService(
                repository,
                systemConfigRepository,
                ossStorageService,
                eciManagerClient
        );
    }

    @Test
    void listReturnsCurrentOssCredentialWithMaskedKeyAndNoSecret() throws Exception {
        UUID id = UUID.randomUUID();
        CloudAccessKey key = ossKey(id, "platform", FAKE_AK, FAKE_SK);
        when(repository.findAllByResourceOrderByCreatedAtDesc(CloudResource.OSS)).thenReturn(List.of(key));
        when(systemConfigRepository.findById(OssAccessCredentialService.OSS_CURRENT_CONFIG_KEY))
                .thenReturn(Optional.of(config(OssAccessCredentialService.OSS_CURRENT_CONFIG_KEY, id)));

        var response = service.list();

        assertEquals(id, response.currentId());
        assertEquals(1, response.items().size());
        assertEquals("LT****01", response.items().get(0).accessKeyHint());
        assertTrue(response.items().get(0).current());
        String json = new ObjectMapper().findAndRegisterModules().writeValueAsString(response);
        assertFalse(json.contains(FAKE_AK));
        assertFalse(json.contains(FAKE_SK));
        assertFalse(json.contains("accessKeySecret"));
    }

    @Test
    void sharedCredentialIsOutsideOssBoundary() {
        UUID id = UUID.randomUUID();
        CloudAccessKey shared = ossKey(id, "shared", FAKE_AK, FAKE_SK);
        shared.setResources(EnumSet.of(CloudResource.ECI_OPENAPI, CloudResource.OSS));
        when(repository.findAllByResourceOrderByCreatedAtDesc(CloudResource.OSS)).thenReturn(List.of(shared));
        when(repository.findById(id)).thenReturn(Optional.of(shared));

        assertTrue(service.list().items().isEmpty());
        BusinessException error = assertThrows(BusinessException.class, () -> service.delete(id));

        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        verify(repository, never()).delete(any(CloudAccessKey.class));
    }

    @Test
    void createStoresOssOnlyCredentialWithoutSelectingIt() {
        when(repository.existsByName("platform")).thenReturn(false);
        when(repository.save(any(CloudAccessKey.class))).thenAnswer(invocation -> {
            CloudAccessKey key = invocation.getArgument(0);
            key.setId(UUID.randomUUID());
            return key;
        });

        var response = service.create(new CreateOssAccessCredentialRequest(
                " platform ",
                " " + FAKE_AK + " ",
                " " + FAKE_SK + " "
        ));

        ArgumentCaptor<CloudAccessKey> saved = ArgumentCaptor.forClass(CloudAccessKey.class);
        verify(repository).save(saved.capture());
        assertEquals(EnumSet.of(CloudResource.OSS), saved.getValue().getResources());
        assertEquals(FAKE_AK, saved.getValue().getAccessKeyId());
        assertEquals(FAKE_SK, saved.getValue().getSecret());
        assertEquals("LT****01", response.accessKeyHint());
        assertFalse(response.current());
        verify(systemConfigRepository, never()).save(any(SystemConfig.class));
    }

    @Test
    void renameChangesOnlyNameAndKeepsStoredSecret() {
        UUID id = UUID.randomUUID();
        CloudAccessKey key = ossKey(id, "old", FAKE_AK, FAKE_SK);
        when(repository.findById(id)).thenReturn(Optional.of(key));
        when(repository.existsByNameAndIdNot("new", id)).thenReturn(false);
        when(repository.save(any(CloudAccessKey.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var response = service.rename(id, new RenameOssAccessCredentialRequest(" new "));

        assertEquals("new", key.getName());
        assertEquals(FAKE_AK, key.getAccessKeyId());
        assertEquals(FAKE_SK, key.getSecret());
        assertEquals("new", response.name());
        assertEquals("LT****01", response.accessKeyHint());
    }

    @Test
    void deleteRejectsCurrentOssCredential() {
        UUID id = UUID.randomUUID();
        CloudAccessKey key = ossKey(id, "platform", FAKE_AK, FAKE_SK);
        when(repository.findById(id)).thenReturn(Optional.of(key));
        when(systemConfigRepository.findById(OssAccessCredentialService.OSS_CURRENT_CONFIG_KEY))
                .thenReturn(Optional.of(config(OssAccessCredentialService.OSS_CURRENT_CONFIG_KEY, id)));

        BusinessException error = assertThrows(BusinessException.class, () -> service.delete(id));

        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        verify(repository, never()).delete(any(CloudAccessKey.class));
    }

    @Test
    void selectHotUpdates8080PersistsCurrentAndSyncs8081() {
        UUID id = UUID.randomUUID();
        CloudAccessKey key = ossKey(id, "platform", FAKE_AK, FAKE_SK);
        when(repository.findById(id)).thenReturn(Optional.of(key));
        when(ossStorageService.getRuntimeConfig()).thenReturn(runtimeConfigWithProviderEndpoints());
        when(systemConfigRepository.save(any(SystemConfig.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var response = service.select(id);

        verify(ossStorageService).applyCredential(FAKE_AK, FAKE_SK);
        verify(eciManagerClient).saveCloudResourceConfigSection("oss", Map.of(
                "ECI_OSS_PUBLIC_ENDPOINT", PUBLIC_ENDPOINT,
                "ECI_OSS_ENDPOINT", ECI_ENDPOINT,
                "ECI_OSS_AUTODL_ENDPOINT", AUTODL_ENDPOINT,
                "ECI_OSS_BUCKET", "shared-bucket",
                "ECI_OSS_REGION", "cn-hangzhou"
        ));
        verify(eciManagerClient, times(1)).putRuntimeCredential(anyString(), anyString(), anyString());
        verify(eciManagerClient).putRuntimeCredential("OSS", FAKE_AK, FAKE_SK);
        ArgumentCaptor<SystemConfig> config = ArgumentCaptor.forClass(SystemConfig.class);
        verify(systemConfigRepository).save(config.capture());
        assertEquals(OssAccessCredentialService.OSS_CURRENT_CONFIG_KEY, config.getValue().getConfigKey());
        assertEquals(id.toString(), config.getValue().getConfigValue());
        assertTrue(response.current());
        assertTrue(response.sync().ok());
        assertEquals(FAKE_SK, key.getSecret());
    }

    private static OssRuntimeConfig runtimeConfigWithProviderEndpoints() {
        OssRuntimeConfig config = mock(OssRuntimeConfig.class);
        when(config.endpoint()).thenReturn(PUBLIC_ENDPOINT);
        when(config.eciEndpoint()).thenReturn(ECI_ENDPOINT);
        when(config.autodlEndpoint()).thenReturn(AUTODL_ENDPOINT);
        when(config.region()).thenReturn("cn-hangzhou");
        when(config.bucket()).thenReturn("shared-bucket");
        return config;
    }

    @Test
    void selectReturnsPartialSyncAndKeepsLocalCurrentWhen8081CredentialFails() {
        UUID id = UUID.randomUUID();
        CloudAccessKey key = ossKey(id, "platform", FAKE_AK, FAKE_SK);
        when(repository.findById(id)).thenReturn(Optional.of(key));
        when(ossStorageService.getRuntimeConfig()).thenReturn(new OssRuntimeConfig(
                "https://oss-cn-hangzhou.aliyuncs.com",
                "cn-hangzhou",
                "shared-bucket",
                "old-key",
                "old-secret",
                false,
                1440
        ));
        when(systemConfigRepository.save(any(SystemConfig.class))).thenAnswer(invocation -> invocation.getArgument(0));
        doThrow(new BusinessException(
                "8081 key failed " + FAKE_AK + " " + FAKE_SK,
                HttpStatus.BAD_GATEWAY
        )).when(eciManagerClient).putRuntimeCredential("OSS", FAKE_AK, FAKE_SK);

        var response = service.select(id);

        assertTrue(response.current());
        assertFalse(response.sync().ok());
        assertTrue(response.sync().configSynced());
        assertFalse(response.sync().credentialSynced());
        assertTrue(response.sync().message().contains("Key"));
        assertFalse(response.sync().message().contains(FAKE_AK));
        assertFalse(response.sync().message().contains(FAKE_SK));
        verify(ossStorageService).applyCredential(FAKE_AK, FAKE_SK);
        verify(systemConfigRepository).save(any(SystemConfig.class));
    }

    @Test
    void testSavedUses8080PublicConnectionPathOnly() {
        UUID id = UUID.randomUUID();
        CloudAccessKey key = ossKey(id, "platform", FAKE_AK, FAKE_SK);
        when(repository.findById(id)).thenReturn(Optional.of(key));

        var response = service.test(id);

        verify(ossStorageService).testConnection(FAKE_AK, FAKE_SK);
        verify(eciManagerClient, never()).testRuntimeCredential(anyString(), anyString(), anyString());
        assertTrue(response.ok());
        assertEquals("LT****01", response.accessKeyHint());
    }

    @Test
    void syncCurrentCredentialCanRecoverOnOrdinaryRetry() {
        UUID id = UUID.randomUUID();
        CloudAccessKey key = ossKey(id, "platform", FAKE_AK, FAKE_SK);
        when(repository.findById(id)).thenReturn(Optional.of(key));
        when(systemConfigRepository.findById(OssAccessCredentialService.OSS_CURRENT_CONFIG_KEY))
                .thenReturn(Optional.of(config(OssAccessCredentialService.OSS_CURRENT_CONFIG_KEY, id)));
        when(ossStorageService.getRuntimeConfig()).thenReturn(new OssRuntimeConfig(
                "https://oss-cn-hangzhou.aliyuncs.com",
                "cn-hangzhou",
                "shared-bucket",
                FAKE_AK,
                FAKE_SK,
                false,
                1440
        ));
        when(eciManagerClient.saveCloudResourceConfigSection("oss", Map.of(
                "ECI_OSS_BUCKET", "shared-bucket",
                "ECI_OSS_REGION", "cn-hangzhou"
        ))).thenThrow(new BusinessException("temporary", HttpStatus.BAD_GATEWAY)).thenReturn(null);

        var first = service.syncCurrentCredential();
        var second = service.syncCurrentCredential();

        assertFalse(first.ok());
        assertTrue(first.credentialSynced());
        assertTrue(second.ok());
        assertTrue(second.configSynced());
        assertTrue(second.credentialSynced());
    }

    @Test
    void deleteRemovesNonCurrentOssCredential() {
        UUID id = UUID.randomUUID();
        CloudAccessKey key = ossKey(id, "old", FAKE_AK, FAKE_SK);
        when(repository.findById(id)).thenReturn(Optional.of(key));
        when(systemConfigRepository.findById(OssAccessCredentialService.OSS_CURRENT_CONFIG_KEY))
                .thenReturn(Optional.of(config(OssAccessCredentialService.OSS_CURRENT_CONFIG_KEY, UUID.randomUUID())));

        service.delete(id);

        verify(repository).delete(key);
    }

    private static CloudAccessKey ossKey(UUID id, String name, String accessKeyId, String secret) {
        CloudAccessKey key = new CloudAccessKey();
        key.setId(id);
        key.setName(name);
        key.setAccessKeyId(accessKeyId);
        key.setSecret(secret);
        key.setResources(EnumSet.of(CloudResource.OSS));
        key.setCreatedAt(Instant.parse("2026-11-30T12:00:00Z"));
        key.setUpdatedAt(Instant.parse("2026-11-30T12:00:00Z"));
        return key;
    }

    private static SystemConfig config(String key, UUID id) {
        SystemConfig config = new SystemConfig();
        config.setConfigKey(key);
        config.setConfigValue(id.toString());
        config.setUpdatedAt(Instant.parse("2026-11-30T12:00:00Z"));
        return config;
    }
}

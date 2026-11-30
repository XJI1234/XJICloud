package com.xjicloud.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.xjicloud.admin.dto.EciAccessCredentialDtos.CreateEciAccessCredentialRequest;
import com.xjicloud.admin.dto.EciAccessCredentialDtos.RenameEciAccessCredentialRequest;
import com.xjicloud.common.BusinessException;
import com.xjicloud.config.EciManagerProperties;
import com.xjicloud.config.SystemConfig;
import com.xjicloud.config.SystemConfigRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.http.HttpStatus;

class EciAccessCredentialServiceTest {

    private static final String FAKE_AK = "LTAItestkey0001";
    private static final String FAKE_SK = "test-secret-value-not-real";

    private CloudAccessKeyRepository repository;
    private SystemConfigRepository systemConfigRepository;
    private EciManagerClient eciManagerClient;
    private EciAccessCredentialService service;

    @BeforeEach
    void setUp() {
        repository = org.mockito.Mockito.mock(CloudAccessKeyRepository.class);
        systemConfigRepository = org.mockito.Mockito.mock(SystemConfigRepository.class);
        eciManagerClient = org.mockito.Mockito.mock(EciManagerClient.class);
        when(systemConfigRepository.findById(anyString())).thenReturn(Optional.empty());
        when(systemConfigRepository.save(any(SystemConfig.class))).thenAnswer(invocation -> invocation.getArgument(0));
        EciManagerProperties properties = new EciManagerProperties(
                "http://127.0.0.1:8081",
                "test-eci-api-key",
                Duration.ofSeconds(3),
                Duration.ofSeconds(20)
        );
        service = new EciAccessCredentialService(
                repository,
                systemConfigRepository,
                eciManagerClient,
                properties
        );
    }

    @Test
    void listMasksEciCredentialAndOmitsSharedRecord() {
        UUID currentId = UUID.randomUUID();
        CloudAccessKey eci = eciKey(currentId, "eci-main");
        CloudAccessKey shared = sharedKey(UUID.randomUUID(), "shared");
        when(repository.findAllByResourceOrderByCreatedAtDesc(CloudResource.ECI_OPENAPI))
                .thenReturn(List.of(shared, eci));
        when(systemConfigRepository.findById(EciAccessCredentialService.ECI_CURRENT_CONFIG_KEY))
                .thenReturn(Optional.of(config(EciAccessCredentialService.ECI_CURRENT_CONFIG_KEY, currentId)));

        var response = service.list();

        assertEquals(currentId, response.currentId());
        assertEquals(1, response.items().size());
        assertEquals("LT****01", response.items().get(0).accessKeyHint());
        assertTrue(response.items().get(0).current());
        assertFalse(response.items().get(0).accessKeyHint().contains(FAKE_AK));
    }

    @Test
    void createSavesIndependentEciCredentialWithoutSelectingIt() {
        UUID savedId = UUID.randomUUID();
        when(repository.existsByName("eci-main")).thenReturn(false);
        when(repository.save(any(CloudAccessKey.class))).thenAnswer(invocation -> {
            CloudAccessKey key = invocation.getArgument(0);
            key.setId(savedId);
            return key;
        });

        var response = service.create(new CreateEciAccessCredentialRequest("eci-main", FAKE_AK, FAKE_SK));

        ArgumentCaptor<CloudAccessKey> saved = ArgumentCaptor.forClass(CloudAccessKey.class);
        verify(repository).save(saved.capture());
        assertEquals(EnumSet.of(CloudResource.ECI_OPENAPI), saved.getValue().getResources());
        assertEquals("", saved.getValue().getLabel());
        assertEquals("LT****01", response.accessKeyHint());
        assertFalse(response.current());
        verify(systemConfigRepository, never()).save(any(SystemConfig.class));
    }

    @Test
    void renameChangesOnlyCredentialName() {
        UUID id = UUID.randomUUID();
        CloudAccessKey key = eciKey(id, "old-name");
        when(repository.findById(id)).thenReturn(Optional.of(key));
        when(repository.existsByNameAndIdNot("new-name", id)).thenReturn(false);
        when(repository.save(key)).thenReturn(key);

        var response = service.rename(id, new RenameEciAccessCredentialRequest(" new-name "));

        assertEquals("new-name", response.name());
        assertEquals(FAKE_AK, key.getAccessKeyId());
        assertEquals(FAKE_SK, key.getSecret());
    }

    @Test
    void selectHotUpdates8081BeforePersistingCurrentId() {
        UUID id = UUID.randomUUID();
        CloudAccessKey key = eciKey(id, "eci-main");
        when(repository.findById(id)).thenReturn(Optional.of(key));

        var response = service.select(id);

        InOrder order = inOrder(eciManagerClient, systemConfigRepository);
        order.verify(eciManagerClient).putRuntimeCredential("ECI_OPENAPI", FAKE_AK, FAKE_SK);
        order.verify(systemConfigRepository).findById(EciAccessCredentialService.ECI_CURRENT_CONFIG_KEY);
        order.verify(systemConfigRepository).save(any(SystemConfig.class));
        ArgumentCaptor<SystemConfig> saved = ArgumentCaptor.forClass(SystemConfig.class);
        verify(systemConfigRepository).save(saved.capture());
        assertEquals(EciAccessCredentialService.ECI_CURRENT_CONFIG_KEY, saved.getValue().getConfigKey());
        assertEquals(id.toString(), saved.getValue().getConfigValue());
        assertTrue(response.current());
    }

    @Test
    void selectDoesNotPersistCurrentWhen8081Fails() {
        UUID id = UUID.randomUUID();
        CloudAccessKey key = eciKey(id, "eci-main");
        when(repository.findById(id)).thenReturn(Optional.of(key));
        doThrow(new BusinessException("eci-manager 不可达", HttpStatus.BAD_GATEWAY))
                .when(eciManagerClient).putRuntimeCredential("ECI_OPENAPI", FAKE_AK, FAKE_SK);

        BusinessException error = assertThrows(BusinessException.class, () -> service.select(id));

        assertEquals(HttpStatus.BAD_GATEWAY, error.getStatus());
        verify(systemConfigRepository, never()).save(any(SystemConfig.class));
    }

    @Test
    void testUsesSavedCredentialAndMasksReturnedDetail() {
        UUID id = UUID.randomUUID();
        CloudAccessKey key = eciKey(id, "eci-main");
        when(repository.findById(id)).thenReturn(Optional.of(key));
        when(eciManagerClient.testRuntimeCredential("ECI_OPENAPI", FAKE_AK, FAKE_SK))
                .thenReturn(new EciManagerClient.TestResult(true, "ok " + FAKE_AK + " " + FAKE_SK));

        var response = service.test(id);

        assertTrue(response.ok());
        assertEquals("LT****01", response.accessKeyHint());
        assertFalse(response.detail().contains(FAKE_AK));
        assertFalse(response.detail().contains(FAKE_SK));
    }

    @Test
    void deleteRejectsCurrentEciCredential() {
        UUID id = UUID.randomUUID();
        CloudAccessKey key = eciKey(id, "eci-main");
        when(repository.findById(id)).thenReturn(Optional.of(key));
        when(systemConfigRepository.findById(EciAccessCredentialService.ECI_CURRENT_CONFIG_KEY))
                .thenReturn(Optional.of(config(EciAccessCredentialService.ECI_CURRENT_CONFIG_KEY, id)));

        BusinessException error = assertThrows(BusinessException.class, () -> service.delete(id));

        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        verify(repository, never()).delete(any(CloudAccessKey.class));
    }

    @Test
    void deleteRemovesNonCurrentEciCredential() {
        UUID id = UUID.randomUUID();
        CloudAccessKey key = eciKey(id, "eci-old");
        when(repository.findById(id)).thenReturn(Optional.of(key));
        when(systemConfigRepository.findById(EciAccessCredentialService.ECI_CURRENT_CONFIG_KEY))
                .thenReturn(Optional.of(config(EciAccessCredentialService.ECI_CURRENT_CONFIG_KEY, UUID.randomUUID())));

        service.delete(id);

        verify(repository).delete(key);
    }

    @Test
    void sharedCredentialIsRejectedByEciBoundary() {
        UUID id = UUID.randomUUID();
        when(repository.findById(id)).thenReturn(Optional.of(sharedKey(id, "shared")));

        BusinessException error = assertThrows(
                BusinessException.class,
                () -> service.test(id)
        );

        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        verify(eciManagerClient, never()).testRuntimeCredential(anyString(), anyString(), anyString());
    }

    private static CloudAccessKey eciKey(UUID id, String name) {
        CloudAccessKey key = new CloudAccessKey();
        key.setId(id);
        key.setName(name);
        key.setAccessKeyId(FAKE_AK);
        key.setSecret(FAKE_SK);
        key.setResources(EnumSet.of(CloudResource.ECI_OPENAPI));
        key.setCreatedAt(Instant.parse("2026-11-30T12:00:00Z"));
        key.setUpdatedAt(Instant.parse("2026-11-30T12:00:00Z"));
        return key;
    }

    private static CloudAccessKey sharedKey(UUID id, String name) {
        CloudAccessKey key = eciKey(id, name);
        key.setResources(EnumSet.of(CloudResource.ECI_OPENAPI, CloudResource.OSS));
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

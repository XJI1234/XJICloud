package com.xjicloud.admin;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.xjicloud.admin.dto.OssAccessCredentialDtos.CreateOssAccessCredentialRequest;
import com.xjicloud.admin.dto.OssAccessCredentialDtos.OssAccessCredentialListResponse;
import com.xjicloud.admin.dto.OssAccessCredentialDtos.OssAccessCredentialResponse;
import com.xjicloud.admin.dto.OssAccessCredentialDtos.OssAccessCredentialSelectResponse;
import com.xjicloud.admin.dto.OssAccessCredentialDtos.OssAccessCredentialTestResponse;
import com.xjicloud.admin.dto.OssAccessCredentialDtos.RenameOssAccessCredentialRequest;
import com.xjicloud.admin.dto.OssSyncStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(OssAccessCredentialController.class)
@Import(CloudAccessKeyControllerAuthTest.TestSecurityConfig.class)
@ContextConfiguration(classes = {
        OssAccessCredentialController.class,
        CloudAccessKeyControllerAuthTest.TestSecurityConfig.class
})
class OssAccessCredentialControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private OssAccessCredentialService service;

    @Test
    void unauthenticatedReturns401() throws Exception {
        mockMvc.perform(get("/api/v1/admin/oss/access-keys"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "USER")
    void nonAdminReturns403() throws Exception {
        mockMvc.perform(get("/api/v1/admin/oss/access-keys"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void listReturnsOnlyMaskedCredentialFields() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.list()).thenReturn(new OssAccessCredentialListResponse(
                id,
                List.of(new OssAccessCredentialResponse(
                        id,
                        "platform",
                        "LT****01",
                        true,
                        Instant.parse("2026-11-30T12:00:00Z")
                ))
        ));

        mockMvc.perform(get("/api/v1/admin/oss/access-keys"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.currentId").value(id.toString()))
                .andExpect(jsonPath("$.data.items[0].name").value("platform"))
                .andExpect(jsonPath("$.data.items[0].accessKeyHint").value("LT****01"))
                .andExpect(jsonPath("$.data.items[0].current").value(true))
                .andExpect(jsonPath("$.data.items[0].accessKeyId").doesNotExist())
                .andExpect(jsonPath("$.data.items[0].accessKeySecret").doesNotExist())
                .andExpect(jsonPath("$.data.items[0].resources").doesNotExist());
    }
    @Test
    @WithMockUser(roles = "ADMIN")
    void createAcceptsFullCredentialAndReturnsMaskedResponse() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.create(any(CreateOssAccessCredentialRequest.class))).thenReturn(
                new OssAccessCredentialResponse(
                        id,
                        "platform",
                        "LT****01",
                        false,
                        Instant.parse("2026-11-30T12:00:00Z")
                )
        );

        mockMvc.perform(post("/api/v1/admin/oss/access-keys")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"platform","accessKeyId":"LTAItestkey0001",
                                 "accessKeySecret":"test-secret-value-not-real"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessKeyHint").value("LT****01"))
                .andExpect(jsonPath("$.data.current").value(false))
                .andExpect(jsonPath("$.data.accessKeyId").doesNotExist())
                .andExpect(jsonPath("$.data.accessKeySecret").doesNotExist());
    }
    @Test
    @WithMockUser(roles = "ADMIN")
    void renameAndDeleteUseOssCredentialBoundary() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.rename(any(UUID.class), any(RenameOssAccessCredentialRequest.class))).thenReturn(
                new OssAccessCredentialResponse(
                        id,
                        "renamed",
                        "LT****01",
                        false,
                        Instant.parse("2026-11-30T12:00:00Z")
                )
        );

        mockMvc.perform(put("/api/v1/admin/oss/access-keys/" + id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"renamed\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("renamed"));
        mockMvc.perform(delete("/api/v1/admin/oss/access-keys/" + id))
                .andExpect(status().isOk());

        verify(service).delete(id);
    }
    @Test
    @WithMockUser(roles = "ADMIN")
    void selectAndTestExposeSyncOutcomeWithoutSecrets() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.select(id)).thenReturn(new OssAccessCredentialSelectResponse(
                id,
                "platform",
                "LT****01",
                true,
                Instant.parse("2026-11-30T12:00:00Z"),
                new OssSyncStatus(true, true, true, "8081 已同步")
        ));
        when(service.test(id)).thenReturn(new OssAccessCredentialTestResponse(
                true,
                "LT****01",
                "OSS 公网连接成功"
        ));

        mockMvc.perform(post("/api/v1/admin/oss/access-keys/" + id + "/select"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.current").value(true))
                .andExpect(jsonPath("$.data.sync.ok").value(true))
                .andExpect(jsonPath("$.data.accessKeySecret").doesNotExist());
        mockMvc.perform(post("/api/v1/admin/oss/access-keys/" + id + "/test"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.ok").value(true))
                .andExpect(jsonPath("$.data.accessKeyHint").value("LT****01"))
                .andExpect(jsonPath("$.data.accessKeySecret").doesNotExist());
    }
}

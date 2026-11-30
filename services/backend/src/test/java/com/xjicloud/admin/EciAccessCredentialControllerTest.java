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

import com.xjicloud.admin.dto.EciAccessCredentialDtos.CreateEciAccessCredentialRequest;
import com.xjicloud.admin.dto.EciAccessCredentialDtos.EciAccessCredentialListResponse;
import com.xjicloud.admin.dto.EciAccessCredentialDtos.EciAccessCredentialResponse;
import com.xjicloud.admin.dto.EciAccessCredentialDtos.EciAccessCredentialSelectResponse;
import com.xjicloud.admin.dto.EciAccessCredentialDtos.EciAccessCredentialTestResponse;
import com.xjicloud.admin.dto.EciAccessCredentialDtos.RenameEciAccessCredentialRequest;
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

@WebMvcTest(EciAccessCredentialController.class)
@Import(CloudAccessKeyControllerAuthTest.TestSecurityConfig.class)
@ContextConfiguration(classes = {
        EciAccessCredentialController.class,
        CloudAccessKeyControllerAuthTest.TestSecurityConfig.class
})
class EciAccessCredentialControllerTest {

    private static final String PATH = "/api/v1/admin/eci/access-keys";

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private EciAccessCredentialService service;

    @Test
    void unauthenticatedReturns401() throws Exception {
        mockMvc.perform(get(PATH))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "USER")
    void nonAdminReturns403() throws Exception {
        mockMvc.perform(get(PATH))
                .andExpect(status().isForbidden());
        mockMvc.perform(post(PATH))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void listReturnsOnlyMaskedEciCredentialFields() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.list()).thenReturn(new EciAccessCredentialListResponse(
                id,
                List.of(new EciAccessCredentialResponse(
                        id,
                        "eci-main",
                        "LT****01",
                        true,
                        Instant.parse("2026-11-30T12:00:00Z")
                ))
        ));

        mockMvc.perform(get(PATH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.currentId").value(id.toString()))
                .andExpect(jsonPath("$.data.items[0].name").value("eci-main"))
                .andExpect(jsonPath("$.data.items[0].accessKeyHint").value("LT****01"))
                .andExpect(jsonPath("$.data.items[0].current").value(true))
                .andExpect(jsonPath("$.data.items[0].accessKeyId").doesNotExist())
                .andExpect(jsonPath("$.data.items[0].accessKeySecret").doesNotExist())
                .andExpect(jsonPath("$.data.items[0].resources").doesNotExist());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void createRenameSelectTestAndDeleteUseIndependentBoundary() throws Exception {
        UUID id = UUID.randomUUID();
        Instant updatedAt = Instant.parse("2026-11-30T12:00:00Z");
        EciAccessCredentialResponse item = new EciAccessCredentialResponse(
                id, "eci-main", "LT****01", false, updatedAt
        );
        when(service.create(any(CreateEciAccessCredentialRequest.class))).thenReturn(item);
        when(service.rename(any(UUID.class), any(RenameEciAccessCredentialRequest.class))).thenReturn(item);
        when(service.select(id)).thenReturn(new EciAccessCredentialSelectResponse(
                id, "eci-main", "LT****01", true, updatedAt
        ));
        when(service.test(id)).thenReturn(new EciAccessCredentialTestResponse(
                true, "LT****01", "ECI 凭据可用"
        ));

        mockMvc.perform(post(PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"eci-main","accessKeyId":"LTAItestkey0001",
                                 "accessKeySecret":"test-secret-value-not-real"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessKeyHint").value("LT****01"))
                .andExpect(jsonPath("$.data.accessKeySecret").doesNotExist());
        mockMvc.perform(put(PATH + "/" + id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"eci-main\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(post(PATH + "/" + id + "/select"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.current").value(true));
        mockMvc.perform(post(PATH + "/" + id + "/test"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.ok").value(true));
        mockMvc.perform(delete(PATH + "/" + id))
                .andExpect(status().isOk());

        verify(service).create(any(CreateEciAccessCredentialRequest.class));
        verify(service).rename(any(UUID.class), any(RenameEciAccessCredentialRequest.class));
        verify(service).select(id);
        verify(service).test(id);
        verify(service).delete(id);
    }
}

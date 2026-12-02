package com.xjicloud.admin;

import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.xjicloud.admin.dto.CloudAccessKeyDtos.CloudAccessKeyListResponse;
import com.xjicloud.admin.dto.CloudAccessKeyDtos.CloudAccessKeySelectResponse;
import com.xjicloud.admin.dto.CloudAccessKeyDtos.SelectCloudAccessKeyRequest;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(CloudAccessKeyController.class)
@Import(CloudAccessKeyControllerAuthTest.TestSecurityConfig.class)
@ContextConfiguration(classes = {CloudAccessKeyController.class, CloudAccessKeyControllerAuthTest.TestSecurityConfig.class})
class CloudAccessKeyControllerAuthTest {

    private static final String PATH = "/api/v1/admin/cloud-access-keys";

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private CloudAccessKeyService cloudAccessKeyService;

    @Test
    void unauthenticatedReturns401() throws Exception {
        mockMvc.perform(get(PATH))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post(PATH + "/" + UUID.randomUUID() + "/select")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"resource\":\"OSS\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "USER")
    void nonAdminReturns403() throws Exception {
        mockMvc.perform(get(PATH))
                .andExpect(status().isForbidden());
        mockMvc.perform(post(PATH + "/" + UUID.randomUUID() + "/select")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"resource\":\"OSS\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void adminCanAccessList() throws Exception {
        when(cloudAccessKeyService.list("OSS"))
                .thenReturn(new CloudAccessKeyListResponse("OSS", null, List.of()));
        mockMvc.perform(get(PATH).queryParam("resource", "OSS"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.resource").value("OSS"));

        verify(cloudAccessKeyService).list("OSS");
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void adminCanSelectForLegacyCaller() throws Exception {
        UUID id = UUID.randomUUID();
        SelectCloudAccessKeyRequest request = new SelectCloudAccessKeyRequest("ECI_OPENAPI");
        when(cloudAccessKeyService.select(id, request)).thenReturn(new CloudAccessKeySelectResponse(
                id,
                "legacy-key",
                "LT****01",
                true,
                List.of("ECI_OPENAPI"),
                List.of("ECI_OPENAPI"),
                Instant.parse("2026-09-19T12:00:00Z"),
                Instant.parse("2026-09-19T12:00:00Z"),
                "ECI_OPENAPI"
        ));

        mockMvc.perform(post(PATH + "/" + id + "/select")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"resource\":\"ECI_OPENAPI\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.appliedResource").value("ECI_OPENAPI"));

        verify(cloudAccessKeyService).select(id, request);
    }

    @EnableWebSecurity
    static class TestSecurityConfig {

        @Bean
        SecurityFilterChain testFilterChain(HttpSecurity http) throws Exception {
            return http
                    .csrf(AbstractHttpConfigurer::disable)
                    .exceptionHandling(ex -> ex
                            .authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                    .authorizeHttpRequests(auth -> auth
                            .requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
                            .anyRequest().authenticated())
                    .build();
        }
    }
}

package com.xjicloud.admin;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.xjicloud.admin.dto.OssConfigResponse;
import com.xjicloud.admin.dto.OssSyncStatus;
import com.xjicloud.admin.dto.UpdateOssConfigRequest;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(AdminController.class)
@Import(CloudAccessKeyControllerAuthTest.TestSecurityConfig.class)
@ContextConfiguration(classes = {
        AdminController.class,
        CloudAccessKeyControllerAuthTest.TestSecurityConfig.class
})
class AdminOssControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private AdminService adminService;

    @Test
    void updateReturnsSyncStatusForPartialFailure() throws Exception {
        when(adminService.updateOssConfig(any(UpdateOssConfigRequest.class), eq("admin"))).thenReturn(
                new OssConfigResponse(
                        Map.of("bucket", "shared-bucket"),
                        new OssSyncStatus(false, true, false, "8081 同步不完整；Key: failed")
                )
        );

        AdminUser admin = new AdminUser();
        admin.setUsername("admin");
        var auth = new UsernamePasswordAuthenticationToken(
                admin,
                null,
                List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))
        );

        mockMvc.perform(put("/api/v1/admin/oss")
                        .with(authentication(auth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"config\":{\"bucket\":\"shared-bucket\"}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.config.bucket").value("shared-bucket"))
                .andExpect(jsonPath("$.data.sync.ok").value(false))
                .andExpect(jsonPath("$.data.sync.configSynced").value(true))
                .andExpect(jsonPath("$.data.sync.credentialSynced").value(false));
    }
}

package com.xjicloud.admin;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.xjicloud.admin.EciManagerCloudResourceConfigDtos.CloudResourceConfigField;
import com.xjicloud.admin.EciManagerCloudResourceConfigDtos.CloudResourceConfigSection;
import com.xjicloud.admin.EciManagerCloudResourceConfigDtos.CloudResourceConfigView;
import com.xjicloud.common.BusinessException;
import com.xjicloud.common.GlobalExceptionHandler;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 8080 云资源配置管理接口契约：管理员鉴权、GET 分组响应、分类 PUT/DELETE 转发文本值、字段错误透传。
 */
@WebMvcTest(CloudResourceConfigController.class)
@Import(CloudAccessKeyControllerAuthTest.TestSecurityConfig.class)
@ContextConfiguration(classes = {
        CloudResourceConfigController.class,
        CloudAccessKeyControllerAuthTest.TestSecurityConfig.class,
        GlobalExceptionHandler.class
})
class CloudResourceConfigControllerTest {

    private static final String PATH = "/api/v1/admin/cloud-resource-config";

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private EciManagerClient eciManagerClient;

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
        mockMvc.perform(put(PATH + "/network")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete(PATH + "/network"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void adminGetReturnsGroupedSections() throws Exception {
        when(eciManagerClient.getCloudResourceConfig()).thenReturn(view("vpc-test-1", "true", "900", "database"));

        mockMvc.perform(get(PATH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.network.id").value("network"))
                .andExpect(jsonPath("$.data.network.label").value("网络"))
                .andExpect(jsonPath("$.data.network.fields[0].key").value("ECI_VPC_ID"))
                .andExpect(jsonPath("$.data.network.fields[0].value").value("vpc-test-1"))
                .andExpect(jsonPath("$.data.network.fields[0].source").value("database"))
                .andExpect(jsonPath("$.data.oss.id").value("oss"))
                .andExpect(jsonPath("$.data.advanced.id").value("advanced"));
    }

    /** PUT 逐个覆盖支持的分类，验证文本值透传及配置响应。 */
    @ParameterizedTest
    @CsvSource({
            "network, ECI_VPC_ID, vpc-test-2",
            "oss, ECI_OSS_ENABLED, true",
            "advanced, ECI_CREATE_TIMEOUT_SEC, 900"
    })
    @WithMockUser(roles = "ADMIN")
    void putForwardsTextValues(String section, String key, String value) throws Exception {
        Map<String, String> values = Map.of(key, value);
        when(eciManagerClient.saveCloudResourceConfigSection(section, values))
                .thenReturn(view("vpc-test-2", "true", "900", "database"));
        String field = "$.data." + section + ".fields[0]";

        mockMvc.perform(put(PATH + "/" + section)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"%s\":\"%s\"}".formatted(key, value)))
                .andExpect(status().isOk())
                .andExpect(jsonPath(field + ".key").value(key))
                .andExpect(jsonPath(field + ".value").value(value))
                .andExpect(jsonPath(field + ".source").value("database"));

        verify(eciManagerClient).saveCloudResourceConfigSection(section, values);
    }

    /** DELETE 逐个验证支持的分类转发到对应的重置操作。 */
    @ParameterizedTest
    @CsvSource({
            "network, ECI_VPC_ID, ''",
            "oss, ECI_OSS_ENABLED, true",
            "advanced, ECI_CREATE_TIMEOUT_SEC, 1800"
    })
    @WithMockUser(roles = "ADMIN")
    void deleteResetsRequestedSection(String section, String key, String value) throws Exception {
        when(eciManagerClient.resetCloudResourceConfigSection(section))
                .thenReturn(view("", "true", "1800", "default"));
        String field = "$.data." + section + ".fields[0]";

        mockMvc.perform(delete(PATH + "/" + section))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data." + section + ".id").value(section))
                .andExpect(jsonPath(field + ".key").value(key))
                .andExpect(jsonPath(field + ".value").value(value))
                .andExpect(jsonPath(field + ".source").value("default"));

        verify(eciManagerClient).resetCloudResourceConfigSection(section);
    }

    /** OSS 和高级分类的字段校验错误都保留 8081 返回的消息。 */
    @ParameterizedTest
    @CsvSource({
            "oss, ECI_OSS_ENABLED, yes, 启用 OSS：只能填写 true 或 false",
            "advanced, ECI_CREATE_TIMEOUT_SEC, 0, 创建超时时间（秒）：必须大于 0"
    })
    @WithMockUser(roles = "ADMIN")
    void fieldErrorFromManagerReturns400WithMessage(String section, String key, String value, String message)
            throws Exception {
        when(eciManagerClient.saveCloudResourceConfigSection(section, Map.of(key, value)))
                .thenThrow(new BusinessException(message, HttpStatus.BAD_REQUEST));

        mockMvc.perform(put(PATH + "/" + section)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"%s\":\"%s\"}".formatted(key, value)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value(message));
    }

    /** 为每个分组提供一个可验证的字段。 */
    private static CloudResourceConfigView view(String vpcId, String ossEnabled, String timeout, String source) {
        return new CloudResourceConfigView(
                new CloudResourceConfigSection("network", "网络", List.of(new CloudResourceConfigField(
                        "ECI_VPC_ID", "VPC", "", vpcId, source, true, "TEXT", "任意文本"))),
                new CloudResourceConfigSection("oss", "OSS", List.of(new CloudResourceConfigField(
                        "ECI_OSS_ENABLED", "启用 OSS", "", ossEnabled, source, false, "BOOLEAN", "只能填写 true 或 false"))),
                new CloudResourceConfigSection("advanced", "高级", List.of(new CloudResourceConfigField(
                        "ECI_CREATE_TIMEOUT_SEC", "创建超时时间（秒）", "创建超时", timeout, source,
                        false, "POSITIVE_INTEGER", "必须是大于 0 的整数")))
        );
    }
}

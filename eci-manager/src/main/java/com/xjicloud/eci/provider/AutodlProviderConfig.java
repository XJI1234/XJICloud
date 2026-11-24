package com.xjicloud.eci.provider;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.xjicloud.eci.config.AutodlProperties;
import com.xjicloud.eci.credential.RuntimeCredentialService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * AutoDL 部署 provider 装配：服务地址来自 {@code eci.autodl.base-url}，Token 每次现读运行时凭据。
 */
@Configuration
public class AutodlProviderConfig {

    @Bean
    public AutodlDeploymentProvider autodlDeploymentProvider(
            AutodlProperties properties, RuntimeCredentialService runtimeCredentials, ObjectMapper objectMapper) {
        return new AutodlDeploymentProvider(properties.getBaseUrl(), runtimeCredentials::autodlToken, objectMapper);
    }
}

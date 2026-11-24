package com.xjicloud.eci.credential;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.xjicloud.eci.config.AutodlProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * AutoDL 只读探针装配：服务地址来自 {@code eci.autodl.base-url}（未配置时探针报未配置）。
 */
@Configuration
public class AutodlCredentialConfig {

    @Bean
    public AutodlCredentialProbe autodlCredentialProbe(AutodlProperties properties, ObjectMapper objectMapper) {
        return new HttpAutodlCredentialProbe(properties.getBaseUrl(), objectMapper);
    }
}

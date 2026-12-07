package com.xjicloud.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;

@ConfigurationProperties(prefix = "xjicloud.oss")
public record OssProperties(
        String endpoint,
        String eciEndpoint,
        String autodlEndpoint,
        String region,
        String bucket,
        String accessKey,
        String secretKey,
        boolean pathStyleAccess,
        int presignExpirationMinutes
) {

    /** 标记 Spring Boot 使用完整构造器绑定，同时保留旧配置构造器兼容现有调用方。 */
    @ConstructorBinding
    public OssProperties {
    }

    /** 兼容旧调用方；新增专用 endpoint 默认留空。 */
    public OssProperties(
            String endpoint,
            String region,
            String bucket,
            String accessKey,
            String secretKey,
            boolean pathStyleAccess,
            int presignExpirationMinutes
    ) {
        this(endpoint, null, null, region, bucket, accessKey, secretKey, pathStyleAccess, presignExpirationMinutes);
    }
}

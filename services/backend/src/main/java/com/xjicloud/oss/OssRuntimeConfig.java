package com.xjicloud.oss;

/** OSS 当前运行时配置；endpoint 为公网兼容值，ECI/AutoDL 专用值可为空。 */
public record OssRuntimeConfig(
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

    /** 兼容旧运行时快照；新增专用 endpoint 视为未配置。 */
    public OssRuntimeConfig(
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

package com.xjicloud.admin.dto;

import java.util.Map;

/** OSS 公共配置；保存时附带 8081 同步结果。 */
public record OssConfigResponse(Map<String, String> config, OssSyncStatus sync) {

    public OssConfigResponse(Map<String, String> config) {
        this(config, null);
    }
}

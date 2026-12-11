package com.xjicloud.job.dto;

/** 训练提交契约：省略云服务商时使用管理端配置的默认值。 */
public record StartTrainingRequest(String provider) {
}

package com.xjicloud.job.dto;

/** 训练提交契约：本次执行选择的云服务商，省略时默认阿里云。 */
public record StartTrainingRequest(String provider) {
}

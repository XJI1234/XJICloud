package com.xjicloud.job;

import com.xjicloud.common.BusinessException;

/** 一次训练执行所使用的云服务商。 */
public enum TrainingProvider {
    ALIYUN,
    AUTODL;

    /** 解析提交请求中的云服务商；省略时沿用阿里云默认。 */
    public static TrainingProvider parse(String value) {
        if (value == null || value.isBlank()) {
            return ALIYUN;
        }
        try {
            return TrainingProvider.valueOf(value.trim());
        } catch (IllegalArgumentException ex) {
            throw new BusinessException("不支持的云服务商: " + value);
        }
    }
}

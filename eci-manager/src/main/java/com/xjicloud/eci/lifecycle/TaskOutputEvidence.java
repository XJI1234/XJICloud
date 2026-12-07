package com.xjicloud.eci.lifecycle;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xjicloud.eci.oss.OssStorageService;
import com.xjicloud.eci.task.EciTaskEntity;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 本次执行输出产物的服务端证据。
 * <p>
 * 任务 env 中声明的 {@code XJI_OUTPUT_OSS_KEY} 必须存在且非空，才算「本次非空模型已成功上传」；
 * 未声明输出的历史/手动任务无需校验。无法访问 OSS 时返回 {@link Outcome#UNAVAILABLE}，调用方不得据此判成功。
 */
@Component
public class TaskOutputEvidence {

    public enum Outcome {
        /** 任务未声明输出对象（历史任务或手动实例），无需产物证据。 */
        NOT_REQUIRED,
        /** 输出对象存在且非空。 */
        CONFIRMED,
        /** 输出对象未上传或为空。 */
        REJECTED,
        /** 当前无法访问 OSS，既不能确认也不能否定。 */
        UNAVAILABLE
    }

    public record Result(Outcome outcome, String detail) {
    }

    private final OssStorageService ossStorageService;
    private final ObjectMapper objectMapper;

    public TaskOutputEvidence(OssStorageService ossStorageService, ObjectMapper objectMapper) {
        this.ossStorageService = ossStorageService;
        this.objectMapper = objectMapper;
    }

    /** 校验任务声明的输出对象；无声明时无需证据。 */
    public Result verify(EciTaskEntity task) {
        String key = declaredOutputKey(task);
        if (!StringUtils.hasText(key)) {
            return new Result(Outcome.NOT_REQUIRED, null);
        }
        long size;
        try {
            size = ossStorageService.objectSize(key);
        } catch (RuntimeException ex) {
            return new Result(Outcome.UNAVAILABLE, "无法确认训练产物（" + key + "）: " + ex.getMessage());
        }
        if (size < 0) {
            return new Result(Outcome.REJECTED, "训练产物未上传: " + key);
        }
        if (size == 0) {
            return new Result(Outcome.REJECTED, "训练产物为空: " + key);
        }

        // 产物只证明“上传过”；正常完成还需要本次执行最后写的完成标记。
        String completionKey = declaredEnvValue(task, "XJI_COMPLETION_OSS_KEY");
        if (!StringUtils.hasText(completionKey)) {
            // 改造前创建的存量任务没有完成标记声明：保持原产物规则，避免在跑任务全部失败。
            return new Result(Outcome.CONFIRMED,
                    "训练产物已确认: " + key + " (" + size + " bytes)；存量任务无完成标记声明");
        }
        long completionSize;
        try {
            completionSize = ossStorageService.objectSize(completionKey);
        } catch (RuntimeException ex) {
            return new Result(Outcome.UNAVAILABLE,
                    "无法确认训练完成标记（" + completionKey + "）: " + ex.getMessage());
        }
        if (completionSize <= 0) {
            return new Result(Outcome.REJECTED, "缺少训练正常完成证据: " + completionKey);
        }
        return new Result(Outcome.CONFIRMED,
                "训练产物与完成标记均已确认: " + key + " (" + size + " bytes)");
    }

    /** 读取任务 env 中声明的输出 key；旧任务或未用 storage 的任务没有该声明。 */
    private String declaredOutputKey(EciTaskEntity task) {
        return declaredEnvValue(task, "XJI_OUTPUT_OSS_KEY");
    }

    /** 读取任务 env 中的指定键；无声明或解析失败时返回 null。 */
    private String declaredEnvValue(EciTaskEntity task, String name) {
        String envJson = task.getEnvJson();
        if (!StringUtils.hasText(envJson)) {
            return null;
        }
        try {
            Map<String, String> env = objectMapper.readValue(envJson, new TypeReference<>() {});
            return env.get(name);
        } catch (JsonProcessingException ex) {
            return null;
        }
    }
}

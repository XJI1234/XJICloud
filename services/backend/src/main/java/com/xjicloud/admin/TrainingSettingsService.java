package com.xjicloud.admin;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xjicloud.common.BusinessException;
import com.xjicloud.config.EciManagerProperties;
import com.xjicloud.config.SystemConfigRepository;
import com.xjicloud.job.TrainingCloudDefaults;
import com.xjicloud.job.TrainingProvider;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/** 管理员维护的完整训练配置；一个原子文档避免读取到半套配置。 */
@Service
public class TrainingSettingsService {
    public static final String KEY = "training.runtime-settings.v1";
    private final SystemConfigRepository repository;
    private final TrainingCloudDefaults defaults;
    private final EciManagerProperties properties;
    private final ObjectMapper mapper;
    @org.springframework.beans.factory.annotation.Value("${training.clouds.autodl.max-steps:15000}")
    private int autodlMaxSteps = 15000;

    public TrainingSettingsService(SystemConfigRepository repository, TrainingCloudDefaults defaults,
            EciManagerProperties properties, ObjectMapper mapper) {
        this.repository = repository;
        this.defaults = defaults;
        this.properties = properties;
        this.mapper = mapper;
    }

    public record Aliyun(String image, String imageSnapshotId, String instanceType, double cpu,
            double memoryGib, int gpu, int shmSizeGib, int maxRuntimeSeconds) { }
    public record Autodl(String imageUuid, List<String> gpuNameSet, int cudaVersion, int gpuCount,
            int cpuNumFrom, int cpuNumTo, int memorySizeFromGib, int memorySizeToGib,
            int priceFromMilli, int priceToMilli, String deploymentType, boolean reuseContainer,
            int maxRuntimeSeconds, int maxSteps) {
        public Autodl(String imageUuid, List<String> gpuNameSet, int cudaVersion, int gpuCount,
                int cpuNumFrom, int cpuNumTo, int memorySizeFromGib, int memorySizeToGib,
                int priceFromMilli, int priceToMilli, String deploymentType, boolean reuseContainer,
                int maxRuntimeSeconds) {
            this(imageUuid, gpuNameSet, cudaVersion, gpuCount, cpuNumFrom, cpuNumTo, memorySizeFromGib,
                    memorySizeToGib, priceFromMilli, priceToMilli, deploymentType, reuseContainer,
                    maxRuntimeSeconds, 15000);
        }
    }
    public record Settings(int maxSteps, boolean aliyunEnabled, boolean autodlEnabled,
            TrainingProvider defaultProvider, Aliyun aliyun, Autodl autodl) { }
    public record View(Settings settings, String revision, String source) { }
    public record Update(Settings settings, String revision) { }

    public Settings get() { return view().settings(); }

    public View view() {
        return repository.findById(KEY).map(row -> new View(parse(row.getConfigValue()),
                revision(row.getConfigValue()), "database"))
                .orElseGet(() -> new View(fallback(), "default", "configuration-file"));
    }

    public View save(Update update) {
        if (update == null || update.settings() == null || update.revision() == null) {
            throw new BusinessException("训练配置及其版本不能为空");
        }
        Settings previous = get();
        validateForSave(update.settings(), previous);
        String json = write(update.settings());
        if (json.length() > 2048) throw new BusinessException("训练配置过长");
        var existing = repository.findById(KEY);
        if (existing.isPresent()) {
            String old = existing.get().getConfigValue();
            if (!revision(old).equals(update.revision())
                    || repository.compareAndSet(KEY, old, json, Instant.now()) != 1) throw conflict();
        } else {
            if (!"default".equals(update.revision())) throw conflict();
            try { repository.insertNew(KEY, json, Instant.now()); } catch (DataIntegrityViolationException ex) { throw conflict(); }
        }
        return new View(update.settings(), revision(json), "database");
    }

    public TrainingProvider resolveProvider(Settings settings, TrainingProvider requested) {
        TrainingProvider chosen = requested == null ? settings.defaultProvider() : requested;
        if (chosen == null || (chosen == TrainingProvider.ALIYUN && !settings.aliyunEnabled())
                || (chosen == TrainingProvider.AUTODL && !settings.autodlEnabled())) {
            throw new BusinessException("所选训练供应商未启用", HttpStatus.CONFLICT);
        }
        return chosen;
    }

    public void validate(Settings settings) {
        validateForSave(settings, null);
    }

    void validateForSave(Settings settings, Settings previous) {
        if (settings == null || settings.maxSteps() < 1 || settings.maxSteps() > 1000000
                || settings.aliyun() == null || settings.autodl() == null) {
            throw new BusinessException("训练步数必须在 1 至 1000000 之间，且供应商配置不能为空");
        }
        resolveProvider(settings, null);
        if (settings.aliyunEnabled() || previous == null || !settings.aliyun().equals(previous.aliyun()))
            validateProvider(settings, TrainingProvider.ALIYUN);
        if (settings.autodlEnabled() || previous == null || !settings.autodl().equals(previous.autodl()))
            validateProvider(settings, TrainingProvider.AUTODL);
    }

    /** 派发前即使供应商已停用，也必须校验排队执行将使用的配置。 */
    public void validateProvider(Settings settings, TrainingProvider provider) {
        Aliyun a = settings.aliyun();
        if (provider == TrainingProvider.ALIYUN) {
            text(a.image(), "阿里云训练镜像", 512);
            if (!a.image().matches("[A-Za-z0-9._:/-]+(?:@sha256:[a-fA-F0-9]{64})?"))
                throw new BusinessException("训练镜像格式无效，不能包含凭据或 URL 参数");
            text(a.instanceType(), "实例规格", 128);
            if (!Double.isFinite(a.cpu()) || !Double.isFinite(a.memoryGib()) || a.cpu() <= 0 || a.memoryGib() <= 0
                    || a.cpu() > 1024 || a.memoryGib() > 16384 || a.gpu() < 1 || a.gpu() > 64
                    || a.shmSizeGib() < 1 || a.shmSizeGib() > a.memoryGib() || a.maxRuntimeSeconds() < 1)
                throw new BusinessException("阿里云训练资源配置无效");
        }
        if (a.imageSnapshotId() != null && a.imageSnapshotId().length() > 128) throw new BusinessException("镜像缓存 ID 过长");
        Autodl d = settings.autodl();
        if (provider == TrainingProvider.AUTODL) {
            text(d.imageUuid(), "AutoDL 镜像 UUID", 128);
            text(d.deploymentType(), "AutoDL 部署类型", 64);
            if (d.gpuNameSet() == null || d.gpuNameSet().isEmpty() || d.gpuNameSet().size() > 16)
                throw new BusinessException("请提供 AutoDL GPU 型号");
            d.gpuNameSet().forEach(name -> text(name, "GPU 型号", 128));
            if (d.cudaVersion() < 111 || d.cudaVersion() > 1000)
                throw new BusinessException("AutoDL CUDA 版本须在 11.1 至 100.0 之间（编码 111 至 1000）");
            if (d.gpuCount() < 1 || d.gpuCount() > 64 || d.cpuNumFrom() < 1
                    || d.cpuNumTo() < d.cpuNumFrom() || d.memorySizeFromGib() < 1
                    || d.memorySizeToGib() < d.memorySizeFromGib() || d.priceFromMilli() < 1
                    || d.priceToMilli() < d.priceFromMilli() || d.maxRuntimeSeconds() < 1
                    || d.maxSteps() < 1 || d.maxSteps() > 1000000)
                throw new BusinessException("AutoDL 训练资源范围无效");
        }
    }

    private Settings fallback() {
        var a = defaults.getClouds().getAliyun();
        var d = defaults.getClouds().getAutodl();
        return new Settings(15000, true, true, TrainingProvider.AUTODL,
                new Aliyun(properties.trainingImage(), a.getImageSnapshotId(), a.getInstanceType(), a.getCpu(),
                        a.getMemoryGib(), a.getGpu(), a.getShmSizeGib(), a.getMaxRuntimeSeconds()),
                new Autodl(d.getImageUuid(), d.getGpuNameSet(), d.getCudaVersion(), d.getGpuCount(),
                        d.getCpuNumFrom(), d.getCpuNumTo(), d.getMemorySizeFromGib(), d.getMemorySizeToGib(),
                        d.getPriceFromMilli(), d.getPriceToMilli(), d.getDeploymentType(), d.isReuseContainer(),
                        d.getMaxRuntimeSeconds(), autodlMaxSteps));
    }
    private Settings parse(String json) {
        try {
            var root = mapper.readTree(json);
            if (root == null) throw new IllegalStateException("训练配置无法读取");
            var autodl = root.path("autodl");
            // Older persisted documents predate this field. Do not replace an explicit zero.
            if (autodl instanceof com.fasterxml.jackson.databind.node.ObjectNode object
                    && !object.has("maxSteps")) {
                object.put("maxSteps", 15000);
            }
            return mapper.treeToValue(root, Settings.class);
        }
        catch (JsonProcessingException ex) { throw new IllegalStateException("训练配置无法读取", ex); }
    }
    private String write(Settings settings) {
        try { return mapper.writeValueAsString(settings); }
        catch (JsonProcessingException ex) { throw new IllegalStateException("训练配置无法序列化", ex); }
    }
    private static void text(String value, String label, int max) {
        if (value == null || value.isBlank() || value.length() > max || value.chars().anyMatch(Character::isISOControl))
            throw new BusinessException(label + "无效");
    }
    private static String revision(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch (NoSuchAlgorithmException ex) { throw new IllegalStateException(ex); }
    }
    private static BusinessException conflict() { return new BusinessException("配置已被修改，请刷新后重试", HttpStatus.CONFLICT); }
}

package com.xjicloud.eci.config;

import com.xjicloud.eci.common.ApiResponse;
import com.xjicloud.eci.common.BusinessException;
import com.xjicloud.eci.credential.RuntimeCredentialEntity;
import com.xjicloud.eci.credential.RuntimeCredentialRepository;
import com.xjicloud.eci.provider.EciProvider;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.*;

/** Internal only. Requires the manager API key plus a per-container channel secret. */
@RestController
@RequestMapping("/api/v1/eci/config-backup")
public class ManagerBackupController {
    private final CloudResourceConfigService config;
    private final CloudResourceConfigRepository cloud;
    private final RuntimeCredentialRepository credentials;
    private final TransactionTemplate tx;
    private final EciProvider provider;
    private final String channel;
    private static final String AK = "current.ECI_OPENAPI.access-key-id";
    private static final String SK = "current.ECI_OPENAPI.secret";
    private static final Set<String> KEYS = Set.of(AK, SK, "current.OSS.access-key-id", "current.OSS.secret", "current.AUTODL.token");

    public ManagerBackupController(CloudResourceConfigService config, CloudResourceConfigRepository cloud,
            RuntimeCredentialRepository credentials, TransactionTemplate tx, EciProvider provider,
            @Value("${XJI_BACKUP_CHANNEL:}") String channel) {
        this.config = config;
        this.cloud = cloud;
        this.credentials = credentials;
        this.tx = tx;
        this.provider = provider;
        this.channel = channel;
    }

    public record State(Map<String,String> cloud, Map<String,String> credentials) {}
    public record Change(State expected, State target) {}

    private State snapshot() {
        var values = new TreeMap<String,String>();
        var keys = new TreeMap<String,String>();
        cloud.findAll().forEach(v -> values.put(v.getConfigKey(), v.getConfigValue()));
        credentials.findAll().forEach(v -> keys.put(v.getConfigKey(), v.getConfigValue()));
        return new State(values, keys);
    }

    @PostMapping
    public ApiResponse<State> exchange(HttpServletRequest request, @RequestHeader("X-Backup-Channel") String key,
            @RequestBody Change change) {
        if (!Set.of("127.0.0.1", "0:0:0:0:0:0:0:1", "::1").contains(request.getRemoteAddr()) || channel.isBlank()
                || !MessageDigest.isEqual(channel.getBytes(StandardCharsets.UTF_8), key.getBytes(StandardCharsets.UTF_8))) {
            throw new BusinessException("备份通道未授权");
        }
        return config.coordinate(() -> {
            State before = snapshot();
            State target = change.target();
            if (target == null) return ApiResponse.ok(before);
            if (!before.equals(change.expected())) throw new BusinessException("云配置已变化，请重新预览");
            var keys = target.credentials();
            if (!KEYS.containsAll(keys.keySet()) || keys.values().stream().anyMatch(v -> v == null || v.isBlank() || v.length() > 2048)
                    || keys.containsKey(AK) != keys.containsKey(SK)
                    || keys.containsKey("current.OSS.access-key-id") != keys.containsKey("current.OSS.secret")) {
                throw new BusinessException("云凭据格式不兼容");
            }
            tx.executeWithoutResult(status -> {
                credentials.deleteAllById(before.credentials().keySet().stream().filter(k -> !keys.containsKey(k)).toList());
                keys.forEach((k,v) -> credentials.save(new RuntimeCredentialEntity(k,v)));
                cloud.deleteByConfigKeyIn(before.cloud().keySet().stream().filter(k -> !target.cloud().containsKey(k)).toList());
                config.restoreOverrides(target.cloud());
            });
            if (keys.containsKey(AK)) provider.reloadAccessKey(keys.get(AK), keys.get(SK));
            return ApiResponse.ok(snapshot());
        });
    }
}

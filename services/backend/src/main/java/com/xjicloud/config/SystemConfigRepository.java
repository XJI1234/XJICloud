package com.xjicloud.config;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;

public interface SystemConfigRepository extends JpaRepository<SystemConfig, String> {
    @Modifying
    @Transactional
    @Query(value = "insert into system_config (config_key, config_value, updated_at) values (:key, :value, :now)", nativeQuery = true)
    int insertNew(@Param("key") String key, @Param("value") String value, @Param("now") Instant now);

    @Modifying
    @Transactional
    @Query("update SystemConfig c set c.configValue = :value, c.updatedAt = :now "
            + "where c.configKey = :key and c.configValue = :previous")
    int compareAndSet(@Param("key") String key, @Param("previous") String previous,
            @Param("value") String value, @Param("now") Instant now);
}

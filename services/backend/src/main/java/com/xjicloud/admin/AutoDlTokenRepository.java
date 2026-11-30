package com.xjicloud.admin;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AutoDlTokenRepository extends JpaRepository<AutoDlToken, UUID> {

    List<AutoDlToken> findAllByOrderByCreatedAtDesc();

    boolean existsByName(String name);

    boolean existsByNameAndIdNot(String name, UUID id);
}

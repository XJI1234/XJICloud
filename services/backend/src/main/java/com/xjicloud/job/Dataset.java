package com.xjicloud.job;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

/** A project's independently uploaded training input. */
@Entity
@Table(name = "datasets")
public class Dataset {
    @Id public UUID id;
    @Column(nullable = false) public UUID projectId;
    @Column(nullable = false) public String name;
    @Column(nullable = false) public String ossPrefix;
    @Column(nullable = false) public int imageCount;
    @Column(nullable = false) public long sizeBytes;
    @Column(nullable = false) public String status;
    @Column(nullable = false, updatable = false) public Instant createdAt;
    @Column(nullable = false) public Instant updatedAt;
}

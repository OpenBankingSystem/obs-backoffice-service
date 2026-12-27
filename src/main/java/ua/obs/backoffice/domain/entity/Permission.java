package ua.obs.backoffice.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "permissions", schema = "backoffice")
public class Permission {
    @Id
    @Column(length = 100)
    private String code;

    @Column(nullable = false, length = 100)
    private String audience;

    @Column(nullable = false, length = 500)
    private String description;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Permission() {
    }

    public Permission(String code, String audience, String description, Instant createdAt) {
        this.code = code;
        this.audience = audience;
        this.description = description;
        this.createdAt = createdAt;
    }

    public void update(String newAudience, String newDescription) {
        if (newAudience != null) this.audience = newAudience;
        if (newDescription != null) this.description = newDescription;
    }

    public String code() { return code; }
    public String audience() { return audience; }
    public String description() { return description; }
    public Instant createdAt() { return createdAt; }
}

package mini_project_group6.office_space_reservation.domain.equipment.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

@Entity
@Table(
        name = "equipment",
        uniqueConstraints = {
            @UniqueConstraint(
                    name = "uq_equipment_name",
                    columnNames = {"name"})
        },
        check = {
            @CheckConstraint(name = "ck_equipment_price", constraint = "price_per_30min >= 0"),
            @CheckConstraint(name = "ck_equipment_quantity", constraint = "total_quantity >= 0")
        })
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Equipment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // 장비명 (빔프로젝터, 화상회의 캠, Mac 젠더 등)
    @Column(nullable = false, length = 100)
    private String name;

    // 장비 1개당 30분 요금
    @Column(name = "price_per_30min", nullable = false, precision = 12, scale = 2)
    private BigDecimal pricePer30min;

    // 총 보유 수량
    @Column(name = "total_quantity", nullable = false)
    private Integer totalQuantity;

    // 사용 여부
    @ColumnDefault("1")
    @Column(name = "is_active", nullable = false, columnDefinition = "TINYINT(1)")
    private boolean isActive = true;

    // 생성일시
    @CreationTimestamp
    @ColumnDefault("CURRENT_TIMESTAMP(3)")
    @Column(
            name = "created_at",
            nullable = false,
            updatable = false,
            columnDefinition = "DATETIME(3)")
    private LocalDateTime createdAt;

    // 수정일시
    @UpdateTimestamp
    @ColumnDefault("CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3)")
    @Column(name = "updated_at", nullable = false, columnDefinition = "DATETIME(3)")
    private LocalDateTime updatedAt;

    public Equipment(String name, BigDecimal pricePer30min, Integer totalQuantity) {
        this.name = name;
        this.pricePer30min = pricePer30min;
        this.totalQuantity = totalQuantity;
    }
}

package mini_project_group6.office_space_reservation.domain.room.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

@Entity
@Table(
        name = "room",
        uniqueConstraints = {
            @UniqueConstraint(
                    name = "uq_room_floor_name",
                    columnNames = {"floor", "name"})
        },
        indexes = {@Index(name = "idx_room_search", columnList = "is_active, floor, capacity")})
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Room {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // 회의실명
    @Column(nullable = false, length = 100)
    private String name;

    // 층수
    @Column(nullable = false)
    private Integer floor;

    // 공간 유형 (1인 좌석 / 회의실)
    @Enumerated(EnumType.STRING)
    @Column(name = "room_type", nullable = false, length = 16)
    private RoomType roomType;

    // 최대 수용 인원
    @Column(nullable = false)
    private Integer capacity;

    // 30분당 기본 이용 요금
    @Column(name = "price_per_30min", nullable = false, precision = 12, scale = 2)
    private BigDecimal pricePer30min;

    // 기본 구비 시설
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "JSON")
    private List<String> facilities = new ArrayList<>();

    // 회의실 설명
    @Column(columnDefinition = "TEXT")
    private String description;

    // 활성화 여부
    @Column(name = "is_active", nullable = false)
    private boolean isActive = true;

    // 생성일시
    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    // 수정일시
    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public Room(
            String name,
            Integer floor,
            RoomType roomType,
            Integer capacity,
            BigDecimal pricePer30min,
            List<String> facilities,
            String description) {

        this.name = name;
        this.floor = floor;
        this.roomType = roomType;
        this.capacity = capacity;
        this.pricePer30min = pricePer30min;
        this.facilities = facilities == null ? new ArrayList<>() : new ArrayList<>(facilities);
        this.description = description;
    }

    // 회의실 정보 수정
    public void update(
            String name,
            Integer floor,
            RoomType roomType,
            Integer capacity,
            BigDecimal pricePer30min,
            List<String> facilities,
            String description) {

        if (name != null) {
            this.name = name;
        }

        if (floor != null) {
            this.floor = floor;
        }

        if (roomType != null) {
            this.roomType = roomType;
        }

        if (capacity != null) {
            this.capacity = capacity;
        }

        if (pricePer30min != null) {
            this.pricePer30min = pricePer30min;
        }

        if (facilities != null) {
            this.facilities = new ArrayList<>(facilities);
        }

        if (description != null) {
            this.description = description;
        }
    }

    // 회의실 비활성화
    public void deactivate() {
        this.isActive = false;
    }

    // 회의실 활성화
    public void activate() {
        this.isActive = true;
    }
}

package com.example.login.block.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

@Table(name="blocks")
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Block {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false)
    private Long blockerId;
    @Column(nullable = false)
    private Long blockedId;

    @CreationTimestamp
    private LocalDateTime createdAt;

    public Block(Long blockerId, Long blockedId){
        this.blockerId = blockerId;
        this.blockedId = blockedId;
    }
}
